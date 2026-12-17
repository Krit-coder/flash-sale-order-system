import { Order, OrderStatus } from './models';

// Higher rank = further along the Saga. Final states share the top rank.
const RANK: Record<OrderStatus, number> = {
  PENDING: 0,
  AWAITING_PAYMENT: 1,
  CONFIRMED: 2,
  REJECTED: 2,
  CANCELLED: 2,
};

export function isFinal(status: OrderStatus): boolean {
  return RANK[status] === 2;
}

/** Returns whichever version of the order is further along, so the UI never moves backwards. */
export function newest(incoming: Order, current?: Order): Order {
  if (!current) return incoming;
  return RANK[incoming.status] >= RANK[current.status] ? incoming : current;
}

export type StepState = 'done' | 'current' | 'failed' | 'todo';

// Tracker steps: [Order placed, Stock reserved, Payment confirmed]
export const STEP_STATES: Record<OrderStatus, StepState[]> = {
  PENDING:          ['done', 'current', 'todo'],
  AWAITING_PAYMENT: ['done', 'done', 'current'],
  CONFIRMED:        ['done', 'done', 'done'],
  REJECTED:         ['done', 'failed', 'todo'],     // sold out: failed at the stock step
  CANCELLED:        ['done', 'done', 'failed'],     // payment failed: compensated
};
