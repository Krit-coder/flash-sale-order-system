import { Component, inject } from '@angular/core';
import { CurrencyPipe } from '@angular/common';
import { toSignal } from '@angular/core/rxjs-interop';
import { ApiService } from '../../core/api.service';
import { OrderStreamService } from '../../core/order-stream.service';

@Component({
  selector: 'app-sale',
  imports: [CurrencyPipe],
  templateUrl: './sale.html',
  styleUrl: './sale.scss',
})
export class Sale {
  private readonly api = inject(ApiService);
  private readonly stream = inject(OrderStreamService);

  protected readonly products = toSignal(this.api.getProducts(), { initialValue: [] });
  protected readonly lastEvent = toSignal(this.stream.orderUpdates$);
}
