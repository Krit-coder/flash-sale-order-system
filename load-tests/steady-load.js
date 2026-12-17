import { check, sleep } from 'k6';
import exec from 'k6/execution';
import { Trend } from 'k6/metrics';
import { createProduct, getOrder, isFinal, placeOrder, reconcile, waitForSettled } from './lib/api.js';

const PROFILE = __ENV.PROFILE || 'steady';             // 'steady' or 'ramp'
const RATE = Number(__ENV.RATE || 50);                  // orders per second (steady)
const DURATION = __ENV.DURATION || '1m';
const SAMPLE = Number(__ENV.SAMPLE || 0.05);             // share of orders followed to the end
const STOCK = 1_000_000;                                // big stock: we measure speed, not sell-outs

// time from POST to a final status (true = show as time in the summary)
const sagaEndToEnd = new Trend('saga_end_to_end', true);

const scenarios = {
    steady: {
        executor: 'constant-arrival-rate',   // OPEN model: RATE orders/s, whether or not the system keeps up
        rate: RATE,
        timeUnit: '1s',
        duration: DURATION,
        preAllocatedVUs: 50,
        maxVUs: 500,
    },
    ramp: {
        executor: 'ramping-arrival-rate',
        startRate: 10,
        timeUnit: '1s',
        preAllocatedVUs: 100,
        maxVUs: 1000,
        stages: [
            { target: 50, duration: '30s' },
            { target: 100, duration: '30s' },
            { target: 200, duration: '30s' },
            { target: 200, duration: '30s' },   // hold at the peak
        ],
    },
};

export const options = {
    scenarios: { [PROFILE]: scenarios[PROFILE] },
    teardownTimeout: '5m',
    thresholds: {
        'http_req_duration{name:place-order}': ['p(95)<500', 'p(99)<1000'],
        'http_req_failed{name:place-order}': ['rate<0.01'],
        saga_end_to_end: ['p(95)<2000'],
    },
};

export function setup() {
    const code = `K6-${Date.now().toString(36).toUpperCase()}`;
    createProduct(code, STOCK, 999);
    console.log(`Profile ${PROFILE}: product ${code}`);
    return { code, userBase: (Date.now() % 1_000_000) * 1000 };
}

export default function (data) {
    const userId = data.userBase + exec.scenario.iterationInTest;
    const started = Date.now();
    const res = placeOrder(userId, data.code);

    if (!check(res, { 'order accepted (202)': r => r.status === 202 })) return;

    // follow ~5% of orders to the end of the Saga
    if (Math.random() < SAMPLE) {
        const id = res.json('id');
        for (let i = 0; i < 120; i++) {                    // up to 30 s
            sleep(0.25);
            const poll = getOrder(id);
            if (poll.status === 200 && isFinal(poll.json('status'))) {
                sagaEndToEnd.add(Date.now() - started);
                return;
            }
        }
    }
}

export function teardown(data) {
    const { stats, product, settled } = waitForSettled(data.code);
    const { sold, accounted } = reconcile(stats, product, STOCK);
    const ok = check(null, {
        'all orders reached a final state': () => settled,
        'stock reconciles across services': () => accounted === STOCK && sold <= STOCK,
    });
    if (!ok) exec.test.fail('Consistency check failed: see RESULT line');
}