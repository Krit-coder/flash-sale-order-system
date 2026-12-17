import { check } from 'k6';
import exec from 'k6/execution';
import { Counter } from 'k6/metrics';
import { createProduct, placeOrder, reconcile, waitForSettled } from './lib/api.js';

const STOCK = Number(__ENV.STOCK || 100);
const BUYERS = Number(__ENV.BUYERS || 2000);
const VUS = Number(__ENV.VUS || 200);

const accepted = new Counter('orders_accepted');
const rateLimited = new Counter('orders_rate_limited');
const otherErrors = new Counter('orders_other_errors');

export const options = {
    scenarios: {
        flash_crowd: {
            executor: 'shared-iterations',   // 200 users share 2,000 orders, each user sends the next as soon as it can
            vus: VUS,
            iterations: BUYERS,
            maxDuration: '2m',
        },
    },
    thresholds: {
        'http_req_duration{name:place-order}': ['p(95)<1000', 'p(99)<2000'],
        'http_req_failed{name:place-order}': ['rate<0.01'],
    },
};

// runs ONCE before the load
export function setup() {
    const code = `K6-${Date.now().toString(36).toUpperCase()}`;
    createProduct(code, STOCK, 999);
    console.log(`Flash sale: ${BUYERS} buyers, ${VUS} concurrent users, ${STOCK} units of ${code}`);
    return { code, userBase: (Date.now() % 1_000_000) * 1000 };
}

// runs once per buyer, in parallel across VUs
export default function (data) {
    const userId = data.userBase + exec.scenario.iterationInTest;   // unique buyer → own rate-limit bucket
    const res = placeOrder(userId, data.code);

    check(res, { 'order accepted (202)': r => r.status === 202 });
    if (res.status === 202) accepted.add(1);
    else if (res.status === 429) rateLimited.add(1);
    else otherErrors.add(1);
}

// runs ONCE after the load: the oversell proof
export function teardown(data) {
    const { stats, product, settled } = waitForSettled(data.code);
    const { sold, accounted } = reconcile(stats, product, STOCK);

    const ok = check(null, {
        'all orders reached a final state': () => settled,
        'never oversold (confirmed <= stock)': () => sold <= STOCK,
        'stock reconciles across services': () => accounted === STOCK,
    });
    if (!ok) exec.test.fail('Consistency check failed: see RESULT line');
}