// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { MemoryRouter } from 'react-router-dom';
import { api, getTokenClaims } from '../api';
import Dashboard from './Dashboard';

vi.mock('../api', () => ({
  api: { get: vi.fn(), put: vi.fn(), post: vi.fn(), patch: vi.fn(), delete: vi.fn() },
  getTokenClaims: vi.fn(),
}));

const farmer = {
  id: 7, name: 'Anita Farmer', phone: '5551234567', village: 'Haliyal', district: 'Uttara Kannada',
  farmType: 'ORGANIC', verified: true, active: true, rating: 4.5, ratingCount: 6,
};
const unverifiedFarmer = { ...farmer, verified: false };
const consumer = { id: 41, name: 'Ravi Consumer', email: 'ravi@example.invalid', phone: '5551000000', address: '12 Main Road', city: 'Haliyal' };
const product = {
  id: 'p-1', farmerId: 7, farmerName: farmer.name, name: 'Spinach', category: 'VEGETABLES',
  pricePerKg: 32, availableQty: 8, harvestDate: '2026-11-28', expiryDate: '2026-12-03', status: 'AVAILABLE',
};
const order = {
  id: 9, consumerId: 41, status: 'DELIVERED', totalAmount: 64, deliveryAddress: '12 Main Road, Haliyal', rated: false,
  items: [{ productName: 'Spinach', quantity: 2, lineTotal: 64 }],
};

function setIdentity(role: 'FARMER' | 'CONSUMER' | 'ADMIN', profileId?: number) {
  vi.mocked(getTokenClaims).mockReturnValue({ sub: 'account@example.invalid', role, profileId });
}
function renderDashboard(props: { consumerView?: 'dashboard' | 'orders'; farmerView?: 'dashboard' | 'listings' | 'add-produce' | 'orders' } = {}) {
  return render(<MemoryRouter><Dashboard {...props}/></MemoryRouter>);
}

describe('role dashboards', () => {
  beforeEach(() => {
    vi.resetAllMocks();
    vi.mocked(api.get).mockImplementation(async (path: string) => {
      if (path === '/farmers') return { data: [unverifiedFarmer] } as never;
      if (path === '/consumers') return { data: [consumer] } as never;
      if (path.startsWith('/farmers/')) return { data: farmer } as never;
      if (path.startsWith('/products')) return { data: [product] } as never;
      if (path.startsWith('/consumers/')) return { data: consumer } as never;
      if (path.startsWith('/orders')) return { data: [order] } as never;
      return { data: [] } as never;
    });
    vi.mocked(api.put).mockResolvedValue({ data: consumer } as never);
    vi.mocked(api.delete).mockResolvedValue({ data: null } as never);
  });

  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
  });

  it('edits and archives a farmer listing using backend APIs', async () => {
    setIdentity('FARMER', farmer.id);
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    renderDashboard({ farmerView: 'listings' });

    expect(screen.queryByRole('button', { name: 'Verify farmer' })).toBeNull();
    expect(await screen.findByText('Spinach')).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: 'Edit' }));
    fireEvent.change(screen.getByLabelText('Produce name'), { target: { value: 'Baby Spinach' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }));
    await waitFor(() => expect(api.put).toHaveBeenCalledWith('/products/p-1', expect.objectContaining({ name: 'Baby Spinach' })));

    fireEvent.click(screen.getByRole('button', { name: 'Remove listing' }));
    await waitFor(() => expect(api.delete).toHaveBeenCalledWith('/products/p-1'));
  });

  it('submits a written rating only for a delivered order', async () => {
    setIdentity('CONSUMER', 41);
    renderDashboard({ consumerView: 'orders' });

    fireEvent.change(await screen.findByLabelText('Rating'), { target: { value: '4' } });
    fireEvent.change(screen.getByLabelText('Review'), { target: { value: 'Good produce' } });
    fireEvent.click(screen.getByRole('button', { name: 'Submit rating' }));

    await waitFor(() => expect(api.put).toHaveBeenCalledWith(
      '/orders/9/rate?value=4&review=Good+produce',
    ));
  });

  it('lets an admin verify a farmer', async () => {
    setIdentity('ADMIN');
    renderDashboard();

    expect(await screen.findByText('Anita Farmer')).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: 'Verify farmer' }));
    await waitFor(() => expect(api.put).toHaveBeenCalledWith('/farmers/7/verify'));
  });

  it('lets an admin view farmers, consumers, products, and all orders', async () => {
    setIdentity('ADMIN');
    renderDashboard();

    expect(await screen.findByText('Ravi Consumer')).toBeTruthy();
    expect(screen.getByText('Spinach')).toBeTruthy();
    expect(screen.getByText('Order #9')).toBeTruthy();
    expect(api.get).toHaveBeenCalledWith('/consumers');
    expect(api.get).toHaveBeenCalledWith('/products');
    expect(api.get).toHaveBeenCalledWith('/orders/admin');
  });

  it('keeps the consumer dashboard separate from account editing and full order history', async () => {
    setIdentity('CONSUMER', 41);
    renderDashboard();

    expect(await screen.findByRole('heading', { name: 'Consumer Dashboard' })).toBeTruthy();
    expect(await screen.findByRole('heading', { name: 'Ravi Consumer' })).toBeTruthy();
    expect(await screen.findByText('Order #9')).toBeTruthy();
    expect(screen.queryByLabelText('Delivery address')).toBeNull();
    expect(screen.queryByRole('button', { name: 'Save Profile & Address' })).toBeNull();
  });

  it('shows farmer profile and verification status on the farmer dashboard', async () => {
    setIdentity('FARMER', farmer.id);
    renderDashboard();
    expect(await screen.findByRole('heading', { name: 'Farmer Dashboard' })).toBeTruthy();
    expect(await screen.findAllByText('Verified')).toHaveLength(2);
    expect(screen.getByRole('link', { name: 'Edit account' }).getAttribute('href')).toBe('/account');
  });
});
