// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { MemoryRouter } from 'react-router-dom';
import { api, getTokenClaims } from '../api';
import ToastViewport from '../components/ToastViewport';
import SystemDemoPage from './SystemDemoPage';

vi.mock('../api', () => ({ api: { get: vi.fn() }, getTokenClaims: vi.fn() }));

describe('Admin system demonstration', () => {
  afterEach(cleanup);
  beforeEach(() => {
    vi.resetAllMocks();
    vi.mocked(getTokenClaims).mockReturnValue({ sub: 'admin@example.invalid', role: 'ADMIN' });
    vi.mocked(api.get).mockImplementation((path: string) => {
      if (path === '/actuator/health') return Promise.resolve({ data: { status: 'UP' } }) as never;
      if (path === '/farmers') return Promise.resolve({ data: [{ id: 5, name: 'Farmer', verified: true, active: true }] }) as never;
      if (path === '/consumers' || path === '/products') return Promise.resolve({ data: [] }) as never;
      if (path === '/orders/admin') return Promise.resolve({ data: [{ id: 12 }] }) as never;
      if (path === '/products/farmers/5/eligibility') return Promise.resolve({ data: { farmerId: 5, eligible: true } }) as never;
      return Promise.reject(new Error('Unexpected endpoint')) as never;
    });
  });

  it('shows actual health/admin data and calls the real Feign diagnostic endpoint', async () => {
    render(<MemoryRouter><ToastViewport/><SystemDemoPage/></MemoryRouter>);
    expect(await screen.findByText('1 orders returned.')).toBeTruthy();
    expect((await screen.findAllByText('UP')).length).toBeGreaterThan(0);
    expect(screen.getByRole('button', { name: 'Refresh checks' })).toBeTruthy();
    expect(screen.getByRole('button', { name: 'Test unauthenticated request' })).toBeTruthy();
    expect(screen.getByRole('main').classList.contains('dash')).toBe(true);
    fireEvent.click(await screen.findByRole('button', { name: /Check farmer #5/ }));
    expect(await screen.findByText(/HTTP 200 · Product Service → Farmer Service/)).toBeTruthy();
    expect(api.get).toHaveBeenCalledWith('/products/farmers/5/eligibility');
  });

  it('demonstrates 401 without attaching the session token', async () => {
    vi.mocked(api.get).mockImplementation((path: string, config?: any) => {
      if (path === '/orders/admin' && config?.anonymousDemoRequest) return Promise.reject({ response: { status: 401 }, config });
      return Promise.resolve({ data: path === '/farmers' ? [] : path === '/orders/admin' ? [{ id: 12 }] : path === '/actuator/health' ? { status: 'UP' } : [] }) as never;
    });
    render(<MemoryRouter><ToastViewport/><SystemDemoPage/></MemoryRouter>);
    fireEvent.click(await screen.findByRole('button', { name: 'Test unauthenticated request' }));
    expect(await screen.findByText(/Actual response: HTTP 401/)).toBeTruthy();
  });
});
