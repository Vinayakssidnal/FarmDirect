import { useCallback, useEffect, useState } from 'react';
import { Navigate } from 'react-router-dom';
import { api, getTokenClaims } from '../api';
import { notify } from '../notifications';

type Check = { status: 'UP' | 'DOWN' | 'UNKNOWN'; detail: string };
type Checks = Record<string, Check>;
type FarmerSummary = { id: number; name: string; verified: boolean; active: boolean };

const unavailable = 'No safe read-only status endpoint is exposed through the Gateway.';

export default function SystemDemoPage() {
  const identity = getTokenClaims();
  const [checks, setChecks] = useState<Checks>({});
  const [farmers, setFarmers] = useState<FarmerSummary[]>([]);
  const [orders, setOrders] = useState<any[]>([]);
  const [lastChecked, setLastChecked] = useState<string>('Not checked');
  const [busy, setBusy] = useState(false);
  const [feignResult, setFeignResult] = useState('Not run');
  const [authProbe, setAuthProbe] = useState('Not run');

  const refresh = useCallback(async () => {
    setBusy(true);
    const next: Checks = {
      Eureka: { status: 'UNKNOWN', detail: unavailable },
      'Auth Service': { status: 'UNKNOWN', detail: unavailable },
      RabbitMQ: { status: 'UNKNOWN', detail: unavailable },
      'Database/PVC persistence': { status: 'UNKNOWN', detail: unavailable },
    };
    const probe = async (name: string, path: string, describe: (data: any) => string) => {
      try {
        const response = await api.get(path);
        next[name] = { status: 'UP', detail: describe(response.data) };
        return response.data;
      } catch {
        next[name] = { status: 'DOWN', detail: 'The routed read-only API check failed; see the notification.' };
        return null;
      }
    };
    try {
      const results = await Promise.all([
        probe('API Gateway', '/actuator/health', data => `Health endpoint returned ${data.status}.`),
        probe('Farmer Service', '/farmers', data => `${Array.isArray(data) ? data.length : 0} farmer profiles returned.`),
        probe('Consumer Service', '/consumers', data => `${Array.isArray(data) ? data.length : 0} consumer profiles returned.`),
        probe('Product Service', '/products', data => `${Array.isArray(data) ? data.length : 0} products returned.`),
        probe('Order Service', '/orders/admin', data => `${Array.isArray(data) ? data.length : 0} orders returned.`),
      ]);
      const farmerData = results[1];
      const orderData = results[4];
      setFarmers(Array.isArray(farmerData) ? farmerData : []);
      setOrders(Array.isArray(orderData) ? orderData : []);
      setChecks(next);
      setLastChecked(new Date().toLocaleString());
      if (orderData !== null) notify(`ADMIN authorization successful. Loaded ${orderData.length} orders.`, 'success');
    } finally {
      setBusy(false);
    }
  }, []);

  useEffect(() => { void refresh(); }, [refresh]);

  async function demonstrateFeign(farmerId: number) {
    setFeignResult('Checking farmer eligibility…');
    try {
      const response = await api.get(`/products/farmers/${farmerId}/eligibility`);
      setFeignResult(`HTTP 200 · Product Service → Farmer Service · Farmer ${response.data.farmerId} eligible: ${response.data.eligible}`);
      notify('Synchronous farmer eligibility check succeeded.', 'success');
    } catch {
      setFeignResult('The live eligibility request failed. See the notification and service logs.');
    }
  }

  async function demonstrate401() {
    setAuthProbe('Sending unauthenticated request…');
    try {
      await api.get('/orders/admin', { anonymousDemoRequest: true });
      setAuthProbe('Unexpected HTTP 200. Check Gateway authorization configuration.');
    } catch (error: any) {
      const status = error.response?.status;
      setAuthProbe(`Actual response: HTTP ${status ?? 'network error'}. Your ADMIN session was preserved.`);
    }
  }

  if (identity?.role !== 'ADMIN') return <Navigate to="/dashboard" replace/>;
  return <main className="dash system-demo-page">
    <div className="section-head"><div><span className="eyebrow">ADMIN · LIVE API CHECKS</span><h1>System Demonstration</h1><p>Checks use existing read-only APIs through the Gateway.</p></div><button className="primary" disabled={busy} onClick={() => void refresh()}>{busy ? 'Checking…' : 'Refresh checks'}</button></div>
    <p>Last checked: {lastChecked}</p>
    <section className="dash-panel"><h2>Service availability</h2><div className="system-checks">{Object.entries(checks).map(([name, check]) => <article className="dash-row" key={name}><b>{name}</b><strong className={`system-status ${check.status.toLowerCase()}`}>{check.status}</strong><span>{check.detail}</span><small>Last checked: {lastChecked}</small></article>)}</div></section>
    <section className="dash-panel"><h2>ADMIN authorization · HTTP 200</h2><p>Live data returned by the protected `GET /orders/admin` endpoint: {orders.length} orders.</p><p>Successful ADMIN API responses confirm role authorization; no order data is changed.</p></section>
    <section className="dash-panel"><h2>Unauthenticated access · HTTP 401</h2><p>This sends a real request to the protected admin orders endpoint without attaching your current token. It does not clear your ADMIN session.</p><button className="mini-action" onClick={() => void demonstrate401()}>Test unauthenticated request</button><p role="status">{authProbe}</p></section>
    <section className="dash-panel"><h2>Synchronous OpenFeign · Product → Farmer</h2><p>Choose a farmer and request its eligibility through Product Service. This read-only operation does not change listings or stock.</p><div className="system-actions">{farmers.map(farmer => <button className="mini-action" key={farmer.id} onClick={() => void demonstrateFeign(farmer.id)}>Check farmer #{farmer.id}{farmer.verified && farmer.active ? ' (verified)' : ''}</button>)}</div><p role="status">{feignResult}</p><small>The diagnostic correlation ID is recorded in Product and Farmer logs; use those logs if the examiner requests the ID.</small></section>
    <section className="dash-panel"><h2>Asynchronous events and infrastructure</h2><p>RabbitMQ topology, outbox-to-consumer event status, Eureka registrations, and PVC persistence have no safe read-only Gateway API in the current application. They are shown as UNKNOWN above where applicable; verify these rubric items using the documented deployment evidence.</p></section>
  </main>;
}
