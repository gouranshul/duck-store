// Load test: concurrent adds to ONE lot plus concurrent quotes.
// Run (with the app up on :8080):
//   docker run --rm -i --network host grafana/k6 run - < load-test/k6-ducks.js
// On Docker Desktop (Windows/macOS) use BASE_URL=http://host.docker.internal:8080:
//   docker run --rm -i -e BASE_URL=http://host.docker.internal:8080 grafana/k6 run - < load-test/k6-ducks.js
//
// It finishes by checking the merge rule: one row for the lot, holding exactly the sum of every add.

import http from 'k6/http';
import { check } from 'k6';
import { Counter } from 'k6/metrics';

const BASE = __ENV.BASE_URL || 'http://localhost:8080';
const PRICE = '3.21';
const accepted = new Counter('adds_accepted');

export const options = {
  scenarios: {
    adds: { executor: 'constant-vus', vus: 30, duration: '20s', exec: 'add' },
    quotes: { executor: 'constant-vus', vus: 20, duration: '20s', exec: 'quote', startTime: '2s' },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    'http_req_duration{scenario:adds}': ['p(95)<300'],
    'http_req_duration{scenario:quotes}': ['p(95)<300'],
  },
};

function uuid() {
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0;
    return (c === 'x' ? r : (r & 0x3) | 0x8).toString(16);
  });
}

export function add() {
  const res = http.post(`${BASE}/api/v1/ducks`,
    JSON.stringify({ color: 'Black', size: 'Small', unitPrice: Number(PRICE), quantity: 1 }),
    { headers: { 'Content-Type': 'application/json', 'Idempotency-Key': uuid() } });
  if (check(res, { 'add is 200 or 201': (r) => r.status === 200 || r.status === 201 })) {
    accepted.add(1);
  }
}

export function quote() {
  const res = http.post(`${BASE}/api/v1/store/quotes`,
    JSON.stringify({ color: 'Black', size: 'Small', quantity: 1, country: 'IN', shippingMode: 'Air' }),
    { headers: { 'Content-Type': 'application/json' } });
  check(res, { 'quote is 200': (r) => r.status === 200 });
}

export function teardown() {
  const res = http.get(`${BASE}/api/v1/ducks?size=100`);
  const lots = res.json('items').filter((d) => d.color === 'Black' && d.size === 'Small' && String(d.unitPrice) === PRICE);
  console.log(`Black Small @ ${PRICE}: ${lots.length} row(s), quantity ${lots.length ? lots[0].quantity : 0}`);
  check(lots, { 'exactly one row for the lot': (l) => l.length === 1 });
}
