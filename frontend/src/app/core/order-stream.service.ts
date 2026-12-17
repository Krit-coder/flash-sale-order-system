import { Injectable, OnDestroy, signal } from '@angular/core';
import { Observable, Subject } from 'rxjs';
import { Order } from './models';

@Injectable({ providedIn: 'root' })
export class OrderStreamService implements OnDestroy {
  private source?: EventSource;
  private readonly updates = new Subject<Order>();

  /** Every order change pushed by the server. */
  readonly orderUpdates$: Observable<Order> = this.updates.asObservable();

  /** true while the SSE connection is open. */
  readonly connected = signal(false);

  connect(): void {
    if (this.source) return;                               // only ever one connection

    this.source = new EventSource('/api/orders/stream');

    this.source.addEventListener('connected', () => this.connected.set(true));

    this.source.addEventListener('order', (event: MessageEvent<string>) => {
      this.connected.set(true);
      this.updates.next(JSON.parse(event.data) as Order);
    });

    // EventSource reconnects by itself; we only show the status
    this.source.onerror = () => this.connected.set(false);
  }

  ngOnDestroy(): void {
    this.source?.close();
  }
}
