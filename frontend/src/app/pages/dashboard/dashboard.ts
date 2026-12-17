import { Component, computed, inject, signal } from '@angular/core';
import { CurrencyPipe, DatePipe, DecimalPipe } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { auditTime, catchError, EMPTY, interval, merge, startWith, switchMap } from 'rxjs';
import { ApiService } from '../../core/api.service';
import { OrderStreamService } from '../../core/order-stream.service';
import { Order, OrderStats, Product } from '../../core/models';
import { newest } from '../../core/order-status';

interface FeedRow {
  order: Order;
  key: string;            // id + status: changes when the status changes → row re-renders and flashes
}

const FEED_SIZE = 50;
const WINDOW_SECONDS = 60;
const NO_STATS: OrderStats = { PENDING: 0, AWAITING_PAYMENT: 0, CONFIRMED: 0, REJECTED: 0, CANCELLED: 0 };

const rowKey = (order: Order) => `${order.id}-${order.status}`;

@Component({
  selector: 'app-dashboard',
  imports: [CurrencyPipe, DatePipe, DecimalPipe],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.scss',
})
export class Dashboard {
  private readonly api = inject(ApiService);
  private readonly stream = inject(OrderStreamService);

  // ---- state ----
  protected readonly stats = signal<OrderStats>(NO_STATS);
  protected readonly products = signal<Product[]>([]);
  protected readonly feed = signal<FeedRow[]>([]);
  protected readonly buckets = signal<number[]>(new Array(WINDOW_SECONDS).fill(0));
  private eventsThisSecond = 0;

  // ---- derived ----
  protected readonly total = computed(() => Object.values(this.stats()).reduce((sum, n) => sum + n, 0));
  protected readonly inProgress = computed(() => this.stats().PENDING + this.stats().AWAITING_PAYMENT);
  protected readonly successRate = computed(() => {
    const s = this.stats();
    const finished = s.CONFIRMED + s.CANCELLED + s.REJECTED;
    return finished === 0 ? null : (s.CONFIRMED / finished) * 100;
  });
  protected readonly eventsPerSecond = computed(() => this.buckets()[WINDOW_SECONDS - 1]);
  protected readonly peak = computed(() => Math.max(...this.buckets()));
  private readonly scale = computed(() => Math.max(1, this.peak()));

  constructor() {
    const updates$ = this.stream.orderUpdates$;

    // 1) live feed + throughput counter
    updates$.pipe(takeUntilDestroyed()).subscribe(order => {
      this.eventsThisSecond++;
      this.upsert(order);
    });

    // 2) counts + stock: refresh on activity (throttled) and every 10 s as a safety net
    const refresh$ = merge(updates$.pipe(auditTime(500)), interval(10_000)).pipe(startWith(null));

    refresh$
      .pipe(switchMap(() => this.api.getStats().pipe(catchError(() => EMPTY))), takeUntilDestroyed())
      .subscribe(stats => this.stats.set(stats));

    refresh$
      .pipe(switchMap(() => this.api.getProducts().pipe(catchError(() => EMPTY))), takeUntilDestroyed())
      .subscribe(products => this.products.set(products));

    // 3) initial feed: merge with any live events that arrived first
    this.api.getRecentOrders()
      .pipe(catchError(() => EMPTY))
      .subscribe(orders => this.feed.update(live => {
        const byId = new Map<number, Order>(orders.map(o => [o.id, o]));
        for (const row of live) {
          byId.set(row.order.id, newest(row.order, byId.get(row.order.id)));
        }
        return [...byId.values()]
          .sort((a, b) => b.id - a.id)
          .slice(0, FEED_SIZE)
          .map(order => ({ order, key: rowKey(order) }));
      }));

    // 4) every second: close the current bucket, start a new one
    interval(1000).pipe(takeUntilDestroyed()).subscribe(() => {
      const count = this.eventsThisSecond;
      this.eventsThisSecond = 0;
      this.buckets.update(b => [...b.slice(1), count]);
    });
  }

  protected barHeight(value: number): number {
    if (value === 0) return 0;
    return Math.max(3, (value / this.scale()) * 100);     // at least 3 so small values are visible
  }

  private upsert(order: Order): void {
    this.feed.update(rows => {
      const index = rows.findIndex(r => r.order.id === order.id);

      if (index === -1) {                                   // a new order: put it on top
        return [{ order, key: rowKey(order) }, ...rows].slice(0, FEED_SIZE);
      }

      const merged = newest(order, rows[index].order);
      if (merged === rows[index].order) return rows;        // stale event: nothing changes

      const copy = [...rows];
      copy[index] = { order: merged, key: rowKey(merged) };
      return copy;
    });
  }
}
