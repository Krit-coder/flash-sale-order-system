export type OrderStatus = 'PENDING' | 'AWAITING_PAYMENT' | 'CONFIRMED' | 'REJECTED' | 'CANCELLED';

// = inventory ProductResponse
export interface Product {
  productCode: string;
  name: string;
  price: number;
  availableQty: number;
  reservedQty: number;
  updatedAt: string | null;
}

// = order-service OrderResponse
export interface Order {
  id: number;
  orderNumber: string;
  userId: number;
  productCode: string;
  quantity: number;
  unitPrice: number | null;      // null until stock is reserved
  totalAmount: number | null;
  status: OrderStatus;
  failureReason: string | null;
  createdAt: string;
  updatedAt: string;
}

// = GET /api/orders/stats
export type OrderStats = Record<OrderStatus, number>;

export interface PlaceOrderRequest {
  userId: number;
  productCode: string;
  quantity: number;
}

export interface PlaceOrderResult {
  order: Order;
  replayed: boolean;             // from the Idempotent-Replayed header
}

// = inventory CreateProductRequest
export interface CreateProductRequest {
  productCode: string;
  name: string;
  price: number;
  initialStock: number;
}
