import http from 'k6/http';
import { sleep } from 'k6';

export const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';   // through the API gateway
const JSON_HEADERS = { 'Content-Type': 'application/json' };
const FINAL = ['CONFIRMED', 'CANCELLED', 'REJECTED'];

export function isFinal(status) {
    return FINAL.includes(status);
}

/** Creates a fresh product for this run, so every test starts clean. */
export function createProduct(code, stock, price) {
    const res = http.post(
        `${BASE_URL}/api/products`,
        JSON.stringify({ productCode: code, name: `k6 drop ${code}`, price, initialStock: stock }),
        { headers: JSON_HEADERS, tags: { name: 'create-product' } },
    );
    if (res.status !== 201) {
        throw new Error(`Could not create product ${code}: ${res.status} ${res.body}`);
    }
}

/** Places one order as one buyer. Only 202 counts as success. */
export function placeOrder(userId, productCode) {
    const idempotencyKey = `k6-${__VU}-${__ITER}-${Date.now()}`;   // unique per attempt
    return http.post(
        `${BASE_URL}/api/orders`,
        JSON.stringify({ userId, productCode, quantity: 1 }),
        {
            headers: { ...JSON_HEADERS, 'Idempotency-Key': idempotencyKey, 'X-User-Id': String(userId) },
            tags: { name: 'place-order' },                         // groups metrics per endpoint
            responseCallback: http.expectedStatuses(202),          // anything else counts as failed
        },
    );
}

export function getOrder(id) {
    return http.get(`${BASE_URL}/api/orders/${id}`, { tags: { name: 'poll-order' } });
}

/**
 * Waits until every order for the product is final and nothing is reserved,
 * then returns order counts (order_db) and stock (inventory_db).
 */
export function waitForSettled(productCode, timeoutSeconds = 90) {
    for (let i = 0; i < timeoutSeconds; i++) {
        const stats = http.get(`${BASE_URL}/api/orders/stats?productCode=${productCode}`,
            { tags: { name: 'settle-check' } }).json();
        const product = http.get(`${BASE_URL}/api/products/${productCode}`,
            { tags: { name: 'settle-check' } }).json();

        const inFlight = stats.PENDING + stats.AWAITING_PAYMENT;
        if (inFlight === 0 && product.reservedQty === 0) {
            return { stats, product, settled: true };
        }
        sleep(1);
    }
    const stats = http.get(`${BASE_URL}/api/orders/stats?productCode=${productCode}`).json();
    const product = http.get(`${BASE_URL}/api/products/${productCode}`).json();
    return { stats, product, settled: false };
}

/** The oversell proof: two services, two databases, one equation. */
export function reconcile(stats, product, stock) {
    const sold = stats.CONFIRMED;                       // 1 unit per order
    const accounted = sold + product.availableQty + product.reservedQty;
    console.log(
        `RESULT  stock=${stock}  confirmed=${sold}  cancelled=${stats.CANCELLED}  ` +
        `rejected=${stats.REJECTED}  available=${product.availableQty}  reserved=${product.reservedQty}  ` +
        `→ ${sold} + ${product.availableQty} + ${product.reservedQty} = ${accounted}`,
    );
    return { sold, accounted };
}