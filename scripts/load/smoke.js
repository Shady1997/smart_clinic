// k6 load test for the main staff flows. Run against STAGING with synthetic data only:
//   k6 run -e BASE=https://staging.example -e EMAIL=load@example.com -e PASSWORD=... -e ORG=... -e CLINIC=... scripts/load/smoke.js
// Raise the per-IP sign-in limit on staging (RATE_LIMIT_AUTH_PER_MINUTE) or log in once per virtual user, as below.
import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
  scenarios: {
    clinic_day: { executor: 'ramping-vus', stages: [{ duration: '2m', target: 50 }, { duration: '5m', target: 50 }, { duration: '1m', target: 0 }] },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],                 // < 1% errors
    'http_req_duration{kind:read}': ['p(95)<500'],  // reads under 500 ms at p95
    'http_req_duration{kind:write}': ['p(95)<900'],
  },
};

const BASE = __ENV.BASE;
export function setup() {
  const r = http.post(`${BASE}/api/v1/auth/login`, JSON.stringify({ email: __ENV.EMAIL, password: __ENV.PASSWORD }),
    { headers: { 'Content-Type': 'application/json' } });
  check(r, { 'login ok': (x) => x.status === 200 });
  return { token: r.json('data.accessToken') };
}

export default function (data) {
  const h = { headers: { Authorization: `Bearer ${data.token}`, 'X-Organization-Id': __ENV.ORG, 'X-Clinic-Id': __ENV.CLINIC, 'Content-Type': 'application/json' } };
  const today = new Date().toISOString().slice(0, 10);
  check(http.get(`${BASE}/api/v1/appointments?from=${today}&to=${today}`, { ...h, tags: { kind: 'read' } }), { agenda: (r) => r.status === 200 });
  check(http.get(`${BASE}/api/v1/patients?q=ah`, { ...h, tags: { kind: 'read' } }), { search: (r) => r.status === 200 });
  const p = http.post(`${BASE}/api/v1/patients`, JSON.stringify({ fullName: `Load Test ${__VU}-${__ITER}` }), { ...h, tags: { kind: 'write' } });
  check(p, { 'create patient': (r) => r.status === 200 });
  if (p.status === 200) {
    const id = p.json('data.id');
    check(http.get(`${BASE}/api/v1/patients/${id}`, { ...h, tags: { kind: 'read' } }), { detail: (r) => r.status === 200 });
    check(http.post(`${BASE}/api/v1/patients/${id}/visits`, JSON.stringify({ visitType: 'NEW_PROBLEM', chiefComplaint: 'Load test' }),
      { ...h, tags: { kind: 'write' } }), { 'start visit': (r) => r.status === 200 });
  }
  check(http.get(`${BASE}/api/v1/notifications/unread-count`, { ...h, tags: { kind: 'read' } }), { bell: (r) => r.status === 200 });
  sleep(1 + Math.random() * 2);
}
