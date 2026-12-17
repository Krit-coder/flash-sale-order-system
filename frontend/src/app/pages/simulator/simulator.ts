import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import {
  catchError, EMPTY, filter, first, from, interval, map, mergeMap, of, Subscription, switchMap, timeout,
} from 'rxjs';
import { ApiService } from '../../core/api.service';
import { OrderStreamService } from '../../core/order-stream.service';
import { Order, OrderStatus, Product } from '../../core/models';
import { isFinal } from '../../core/order-status';
import { describeError } from '../../core/http-errors';

type Phase = 'idle' | 'creating' | 'firing' | 'settling' | 'verifying' | 'done' | 'error';

interface Verdict {
  initial: number;
  sold: number;
  available: number;
  reserved: number;
  consistent: boolean;     // sold + available + reserved === initial
  oversold: number;
  unfinished: number;      // accepted orders that never reached a final state
}

const MAX_IN_FLIGHT = 50;           // the browser itself caps this at ~6 per origin
const SETTLE_TIMEOUT_MS = 60_000;   // give up waiting for outcomes after 60 s

const pct = (part: number, whole: number) => (whole === 0 ? 0 : Math.min(100, (part / whole) * 100));

@Component({
  selector: 'app-simulator',
  imports: [DecimalPipe],
  templateUrl: './simulator.html',
  styleUrl: './simulator.scss',
})
export class Simulator {
  private readonly api = inject(ApiService);
  private readonly stream = inject(OrderStreamService);

  // ---- config (editable while idle) ----
  protected readonly stock = signal(10);
  protected readonly buyers = signal(200);
  protected readonly price = signal(999);
  protected readonly sameUser = signal(false);

  // ---- run state ----
  protected readonly phase = signal<Phase>('idle');
  protected readonly productCode = signal<string | null>(null);
  protected readonly sent = signal(0);
  protected readonly accepted = signal(0);
  protected readonly throttled = signal(0);
  protected readonly httpFailed = signal(0);
  protected readonly confirmed = signal(0);
  protected readonly cancelled = signal(0);
  protected readonly rejected = signal(0);
  protected readonly elapsedMs = signal(0);
  protected readonly verdict = signal<Verdict | null>(null);
  protected readonly error = signal<string | null>(null);

  protected readonly settled = computed(() => this.confirmed() + this.cancelled() + this.rejected());
  protected readonly running = computed(() =>
    ['creating', 'firing', 'settling', 'verifying'].includes(this.phase()));
  protected readonly sentPct = computed(() => pct(this.sent(), this.runBuyers));
  protected readonly settledPct = computed(() => pct(this.settled(), this.accepted()));

  // ---- internals ----
  private runStock = 0;
  private runBuyers = 0;
  private finals = new Map<number, OrderStatus>();
  private firingDone = false;
  private startedAt = 0;
  private subs = new Subscription();
  private ticker?: Subscription;
  private settleTimer?: ReturnType<typeof setTimeout>;

  constructor() {
    inject(DestroyRef).onDestroy(() => this.stop());   // leaving the page cancels a running test
  }

  // ---------- config inputs ----------

  protected setNumber(target: 'stock' | 'buyers' | 'price', event: Event, min: number, max: number): void {
    const value = Math.round(Number((event.target as HTMLInputElement).value));
    if (Number.isFinite(value)) this[target].set(Math.min(max, Math.max(min, value)));
  }

  protected toggleSameUser(event: Event): void {
    this.sameUser.set((event.target as HTMLInputElement).checked);
  }

  // ---------- the run ----------

  protected run(): void {
    this.reset();
    this.runStock = this.stock();
    this.runBuyers = this.buyers();

    const code = `SIM-${Date.now().toString(36).toUpperCase()}`;
    this.productCode.set(code);
    this.phase.set('creating');

    this.api.createProduct({
      productCode: code,
      name: `Flash drop ${code}`,
      price: this.price(),
      initialStock: this.runStock,
    }).subscribe({
      next: () => this.fire(code),
      error: (err: HttpErrorResponse) => this.fail(describeError(err)),
    });
  }

  private fire(code: string): void {
    // 1) listen FIRST, so no outcome is missed
    this.subs.add(this.stream.orderUpdates$
      .pipe(filter(order => order.productCode === code))
      .subscribe(order => this.onOrderEvent(order)));

    this.phase.set('firing');
    this.startedAt = performance.now();
    this.ticker = interval(100).subscribe(() =>
      this.elapsedMs.set(Math.round(performance.now() - this.startedAt)));
    this.settleTimer = setTimeout(() => this.verify(code), SETTLE_TIMEOUT_MS);

    // 2) fire every buyer, up to MAX_IN_FLIGHT at a time
    const sameUser = this.sameUser();
    const buyerIds = Array.from({ length: this.runBuyers }, (_, i) => i);

    this.subs.add(from(buyerIds).pipe(
      mergeMap(i => this.api.placeOrder(
          { userId: sameUser ? 1 : 100_000 + i, productCode: code, quantity: 1 },
          crypto.randomUUID(),
        ).pipe(
          map(() => 202),
          catchError((err: HttpErrorResponse) => of(err.status)),   // one failure must not stop the rest
        ),
        MAX_IN_FLIGHT),
    ).subscribe({
      next: status => this.onResponse(status),
      complete: () => {
        this.firingDone = true;
        this.phase.set('settling');
        this.checkSettled(code);
      },
    }));
  }

  private onResponse(status: number): void {
    this.sent.update(n => n + 1);
    if (status === 202) this.accepted.update(n => n + 1);
    else if (status === 429) this.throttled.update(n => n + 1);
    else this.httpFailed.update(n => n + 1);
  }

  private onOrderEvent(order: Order): void {
    if (!isFinal(order.status) || this.finals.has(order.id)) return;   // count each order once
    this.finals.set(order.id, order.status);

    if (order.status === 'CONFIRMED') this.confirmed.update(n => n + 1);
    else if (order.status === 'CANCELLED') this.cancelled.update(n => n + 1);
    else this.rejected.update(n => n + 1);

    this.checkSettled(order.productCode);
  }

  private checkSettled(code: string): void {
    if (this.firingDone && this.settled() >= this.accepted()) this.verify(code);
  }

  // 3) ask the SERVER for the truth once nothing is left in checkout
  private verify(code: string): void {
    if (this.phase() === 'verifying' || this.phase() === 'done') return;
    clearTimeout(this.settleTimer);
    this.ticker?.unsubscribe();
    this.elapsedMs.set(Math.round(performance.now() - this.startedAt));
    this.phase.set('verifying');

    this.subs.add(interval(500).pipe(
      switchMap(() => this.api.getProduct(code).pipe(catchError(() => EMPTY))),
      first(product => product.reservedQty === 0),
      timeout({ first: 15_000 }),
    ).subscribe({
      next: product => this.finish(product),
      error: () => this.fail('Stock did not settle within 15 s. Is inventory-service running?'),
    }));
  }

  private finish(product: Product): void {
    const sold = this.confirmed();                 // quantity is 1 per order
    const initial = this.runStock;
    this.verdict.set({
      initial,
      sold,
      available: product.availableQty,
      reserved: product.reservedQty,
      consistent: sold + product.availableQty + product.reservedQty === initial,
      oversold: Math.max(0, sold - initial),
      unfinished: Math.max(0, this.accepted() - this.settled()),
    });
    this.phase.set('done');
    this.stop();
  }

  private fail(message: string): void {
    this.stop();
    this.error.set(message);
    this.phase.set('error');
  }

  private stop(): void {
    this.subs.unsubscribe();
    this.subs = new Subscription();
    this.ticker?.unsubscribe();
    clearTimeout(this.settleTimer);
  }

  private reset(): void {
    this.stop();
    this.finals.clear();
    this.firingDone = false;
    for (const counter of [this.sent, this.accepted, this.throttled, this.httpFailed,
      this.confirmed, this.cancelled, this.rejected, this.elapsedMs]) {
      counter.set(0);
    }
    this.verdict.set(null);
    this.error.set(null);
  }
}
