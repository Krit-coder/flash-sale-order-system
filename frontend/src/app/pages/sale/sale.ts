import { Component, computed, inject, signal } from '@angular/core';
import { CurrencyPipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {auditTime, catchError, EMPTY, filter, finalize, interval, switchMap} from 'rxjs';
import { ApiService } from '../../core/api.service';
import { OrderStreamService } from '../../core/order-stream.service';
import { Order, PlaceOrderRequest, Product } from '../../core/models';
import { isFinal, newest, STEP_STATES, StepState } from '../../core/order-status';
import { describeError } from '../../core/http-errors';

interface TrackedOrder {
  order: Order;
  key: string;            // the Idempotency-Key used
  replayed: boolean;
  startedAt: number;      // when Buy was clicked
  finishedMs?: number;    // click → final state
}

const PAYMENT_LIMIT = 100_000;

// products created by the load simulator (SIM-) and k6 (K6-) are hidden on the sale page
const isTestProduct = (code: string) => code.startsWith('SIM-') || code.startsWith('K6-');

@Component({
  selector: 'app-sale',
  imports: [CurrencyPipe],
  templateUrl: './sale.html',
  styleUrl: './sale.scss',
})
export class Sale {
  private readonly api = inject(ApiService);
  private readonly stream = inject(OrderStreamService);

  // ---- product ----
  protected readonly products = signal<Product[]>([]);
  protected readonly selectedCode = signal<string | null>(null);
  protected readonly loadError = signal<string | null>(null);
  protected readonly product = computed(() => {
    const list = this.products();
    return list.find(p => p.productCode === this.selectedCode()) ?? list[0] ?? null;
  });
  protected readonly soldOut = computed(() => (this.product()?.availableQty ?? 0) === 0);

  // ---- form ----
  protected readonly userId = signal(Math.floor(Math.random() * 1000) + 1);
  protected readonly quantity = signal(1);
  protected readonly total = computed(() => (this.product()?.price ?? 0) * this.quantity());
  protected readonly overLimit = computed(() => this.total() > PAYMENT_LIMIT);

  // ---- orders ----
  protected readonly submitting = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly myOrders = signal<TrackedOrder[]>([]);
  protected readonly current = computed(() => this.myOrders()[0] ?? null);
  protected readonly lastKey = signal<string | null>(null);

  protected readonly steps = ['Order placed', 'Stock reserved', 'Payment confirmed'];

  // latest event seen per order id: covers events that arrive BEFORE the POST response
  private readonly seen = new Map<number, Order>();

  constructor() {
    this.api.getProducts().subscribe({
      next: list => {
        list = list.filter(p => !isTestProduct(p.productCode));
        this.products.set(list);
        const firstInStock = list.find(p => p.availableQty > 0) ?? list[0];
        this.selectedCode.set(firstInStock?.productCode ?? null);
      },
      error: (err: HttpErrorResponse) => this.loadError.set(describeError(err)),
    });

    // 1) every live event: update my tracked orders
    this.stream.orderUpdates$
      .pipe(takeUntilDestroyed())
      .subscribe(order => this.onLiveUpdate(order));

    // 2) live stock: refetch the shown product when its orders change (throttled)
    this.stream.orderUpdates$
      .pipe(
        filter(order => order.productCode === this.product()?.productCode),
        auditTime(300),
        switchMap(order => this.api.getProduct(order.productCode).pipe(catchError(() => EMPTY))),
        takeUntilDestroyed(),
      )
      .subscribe(fresh =>
        this.products.update(list => list.map(p => (p.productCode === fresh.productCode ? fresh : p))));

    // 3) safety net: refresh stock every 10 s even if a live-triggered refresh failed
    interval(10_000)
      .pipe(
        switchMap(() => this.api.getProducts().pipe(catchError(() => EMPTY))),
        takeUntilDestroyed(),
      )
      .subscribe(list => this.products.set(list.filter(p => !isTestProduct(p.productCode))));
  }

  // ---- UI actions ----

  protected setUserId(event: Event): void {
    const value = Number((event.target as HTMLInputElement).value);
    if (Number.isInteger(value) && value > 0) this.userId.set(value);
  }

  protected changeQuantity(delta: number): void {
    this.quantity.update(q => Math.min(5, Math.max(1, q + delta)));
  }

  protected buy(): void {
    this.submit(crypto.randomUUID());           // a NEW key for every click
  }

  protected resendSameKey(): void {
    const key = this.lastKey();
    if (key) this.submit(key);                  // same key: replay (or 409 if the body changed)
  }

  protected stepState(order: Order, index: number): StepState {
    return STEP_STATES[order.status][index];
  }

  // ---- internals ----

  private submit(key: string): void {
    const product = this.product();
    if (!product) return;

    const request: PlaceOrderRequest = {
      userId: this.userId(),
      productCode: product.productCode,
      quantity: this.quantity(),
    };
    const startedAt = performance.now();

    this.submitting.set(true);
    this.error.set(null);
    this.lastKey.set(key);

    this.api.placeOrder(request, key)
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: ({ order, replayed }) => this.track(order, key, replayed, startedAt),
        error: (err: HttpErrorResponse) => this.error.set(describeError(err)),
      });
  }

  private track(order: Order, key: string, replayed: boolean, startedAt: number): void {
    const latest = newest(this.seen.get(order.id) ?? order, order);
    this.myOrders.update(list => {
      const previous = list.find(t => t.order.id === order.id);
      const tracked: TrackedOrder = {
        order: latest,
        key,
        replayed,
        startedAt: previous?.startedAt ?? startedAt,
        finishedMs: previous?.finishedMs,
      };
      this.markFinished(tracked);
      return [tracked, ...list.filter(t => t.order.id !== order.id)].slice(0, 10);
    });
  }

  private onLiveUpdate(order: Order): void {
    this.seen.set(order.id, newest(order, this.seen.get(order.id)));
    if (this.seen.size > 500) {
      this.seen.delete(this.seen.keys().next().value!);   // drop the oldest entry
    }

    this.myOrders.update(list => list.map(t => {
      if (t.order.id !== order.id) return t;
      const updated = { ...t, order: newest(order, t.order) };
      this.markFinished(updated);
      return updated;
    }));
  }

  private markFinished(tracked: TrackedOrder): void {
    if (tracked.finishedMs === undefined && isFinal(tracked.order.status)) {
      tracked.finishedMs = Math.round(performance.now() - tracked.startedAt);
    }
  }
}
