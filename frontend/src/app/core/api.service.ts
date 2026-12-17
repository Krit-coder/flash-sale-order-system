import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { map, Observable } from 'rxjs';
import {CreateProductRequest, Order, OrderStats, PlaceOrderRequest, PlaceOrderResult, Product} from './models';

@Injectable({ providedIn: 'root' })
export class ApiService {
  private readonly http = inject(HttpClient);

  getProducts(): Observable<Product[]> {
    return this.http.get<Product[]>('/api/products');
  }

  getProduct(code: string): Observable<Product> {
    return this.http.get<Product>(`/api/products/${code}`);
  }

  getOrder(id: number): Observable<Order> {
    return this.http.get<Order>(`/api/orders/${id}`);
  }

  getRecentOrders(): Observable<Order[]> {
    return this.http.get<Order[]>('/api/orders/recent');
  }

  getStats(): Observable<OrderStats> {
    return this.http.get<OrderStats>('/api/orders/stats');
  }

  placeOrder(request: PlaceOrderRequest, idempotencyKey: string): Observable<PlaceOrderResult> {
    return this.http
      .post<Order>('/api/orders', request, {
        observe: 'response',                       // we need headers, not just the body
        headers: {
          'Idempotency-Key': idempotencyKey,
          'X-User-Id': String(request.userId),     // the gateway rate-limits per user
        },
      })
      .pipe(map(res => ({
        order: res.body!,
        replayed: res.headers.get('Idempotent-Replayed') === 'true',
      })));
  }

  createProduct(request: CreateProductRequest): Observable<Product> {
    return this.http.post<Product>('/api/products', request);
  }
}
