// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { MemoryRouter } from 'react-router-dom';
import { api, getTokenClaims } from '../api';
import App from './App';

vi.mock('../api', () => ({ api: { get: vi.fn(), post: vi.fn(), put: vi.fn() }, getTokenClaims: vi.fn(() => null) }));

const products = [{
  id: 'p-1',
  farmerId: 7,
  name: 'Fresh spinach',
  category: 'VEGETABLES',
  farmerName: 'Anita',
  pricePerKg: 32,
  availableQty: 8,
  harvestDate: '2026-11-28',
  expiryDate: '2026-12-03',
  status: 'AVAILABLE',
}];
const merchi = { ...products[0], id: 'merchi-id', name: 'Merchi', category: 'VEGETABLE', farmerName: 'Verified Farmer', pricePerKg: 15, availableQty: 20 };

describe('marketplace cart', () => {
  afterEach(cleanup);

  beforeEach(() => {
    vi.resetAllMocks();
    vi.mocked(api.get).mockResolvedValue({ data: products } as never);
    vi.mocked(getTokenClaims).mockReturnValue(null);
  });

  it('adds produce, updates quantities, and removes it from the basket', async () => {
    render(<MemoryRouter><App/></MemoryRouter>);
    fireEvent.click(await screen.findByRole('button', { name: /Add to basket/ }));
    fireEvent.click(document.querySelector<HTMLButtonElement>('button.basket')!);

    const quantity = await screen.findByRole('spinbutton');
    expect((quantity as HTMLInputElement).value).toBe('1');
    fireEvent.change(quantity, { target: { value: '2' } });
    expect(await screen.findByText(/64\.00/)).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: 'Remove' }));
    expect(await screen.findByText(/basket is waiting/i)).toBeTruthy();
  });

  it('preserves the basket and shows a useful message when stock reservation fails', async () => {
    vi.mocked(getTokenClaims).mockReturnValue({ sub: 'buyer@example.invalid', role: 'CONSUMER', profileId: 41 });
    vi.mocked(api.post).mockRejectedValue({ response: { status: 503, data: { message: 'Product service is temporarily unavailable.' } } });
    render(<MemoryRouter><App/></MemoryRouter>);

    fireEvent.click(await screen.findByRole('button', { name: /Add to basket/ }));
    fireEvent.click(document.querySelector<HTMLButtonElement>('button.basket')!);
    fireEvent.click(await screen.findByRole('button', { name: /Place order/ }));

    expect(await screen.findByText('Product service is temporarily unavailable.')).toBeTruthy();
    expect(screen.getByText(/Fresh spinach · ₹32\/kg/)).toBeTruthy();
    expect(screen.getByRole('button', { name: /Place order/ })).toBeTruthy();
  });

  it('redirects protected account routes to login when no JWT identity exists', async () => {
    render(<MemoryRouter initialEntries={['/account']}><App/></MemoryRouter>);

    expect(await screen.findByRole('heading', { name: 'Good to see you.' })).toBeTruthy();
    expect(screen.getByLabelText('Email')).toBeTruthy();
  });

  it('renders the live-eligible Merchi listing from the marketplace response', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: [merchi] } as never);
    render(<MemoryRouter><App/></MemoryRouter>);
    expect(await screen.findByRole('link', { name: 'Merchi' })).toBeTruthy();
    expect(screen.getByText('20 kg available')).toBeTruthy();
    expect(screen.getByText(/15/)).toBeTruthy();
  });

  it('refreshes the catalogue when login navigation returns to Marketplace', async () => {
    vi.mocked(api.get)
      .mockResolvedValueOnce({ data: [] } as never)
      .mockResolvedValue({ data: [merchi] } as never);
    vi.mocked(api.post).mockResolvedValueOnce({ data: { accessToken: 'login-jwt' } } as never);
    render(<MemoryRouter initialEntries={['/login']}><App/></MemoryRouter>);
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'buyer@example.invalid' } });
    fireEvent.change(screen.getByLabelText('Password'), { target: { value: 'valid-password' } });
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByRole('link', { name: 'Merchi' })).toBeTruthy();
    expect(api.get).toHaveBeenCalledTimes(2);
  });

  it('renders the dedicated consumer account profile instead of the dashboard/orders view', async () => {
    vi.mocked(getTokenClaims).mockReturnValue({ sub: 'buyer@example.invalid', role: 'CONSUMER', profileId: 41 });
    vi.mocked(api.get).mockImplementation((path: string) => path === '/consumers/41'
      ? Promise.resolve({ data: { id: 41, name: 'Consumer One', email: 'buyer@example.invalid', phone: '5550000000', address: 'Farm Road', city: 'Hubballi' } }) as never
      : Promise.resolve({ data: [] }) as never);
    render(<MemoryRouter initialEntries={['/account']}><App/></MemoryRouter>);
    expect(await screen.findByRole('heading', { name: 'My Account' })).toBeTruthy();
    expect(await screen.findByDisplayValue('Consumer One')).toBeTruthy();
    expect(screen.getByLabelText('Delivery address')).toBeTruthy();
    expect(screen.getByRole('button', { name: 'Save Profile & Address' })).toBeTruthy();
    expect(screen.queryByText('Order history')).toBeNull();
    expect(api.get).toHaveBeenCalledWith('/consumers/41');
    expect(api.get).not.toHaveBeenCalledWith('/orders?consumerId=41');
  });

  it('shows only consumer order history on /orders', async () => {
    vi.mocked(getTokenClaims).mockReturnValue({ sub: 'buyer@example.invalid', role: 'CONSUMER', profileId: 41 });
    vi.mocked(api.get).mockImplementation((path: string) => path === '/orders?consumerId=41'
      ? Promise.resolve({ data: [{ id: 93, consumerId: 41, status: 'DELIVERED', totalAmount: 30, deliveryAddress: '8 Garden Road, Hubballi', rated: true, ratingReview: 'Very fresh', items: [{ productName: 'Merchi', quantity: 2, lineTotal: 30 }] }] }) as never
      : Promise.resolve({ data: [] }) as never);
    render(<MemoryRouter initialEntries={['/orders']}><App/></MemoryRouter>);
    expect(await screen.findByRole('heading', { name: 'My Orders' })).toBeTruthy();
    expect(await screen.findByText('Order #93')).toBeTruthy();
    expect(screen.getByText(/Merchi.*2 kg/)).toBeTruthy();
    expect(screen.getByText('Delivery: 8 Garden Road, Hubballi')).toBeTruthy();
    expect(screen.getByText('₹30.00')).toBeTruthy();
    expect(screen.getByText(/Very fresh/)).toBeTruthy();
    expect(screen.queryByLabelText('Delivery address')).toBeNull();
    expect(screen.queryByRole('button', { name: 'Save Profile & Address' })).toBeNull();
    expect(api.get).toHaveBeenCalledWith('/orders?consumerId=41');
    expect(api.get).not.toHaveBeenCalledWith('/consumers/41');
  });

  it('keeps the consumer dashboard distinct from account editing and full order history', async () => {
    vi.mocked(getTokenClaims).mockReturnValue({ sub: 'buyer@example.invalid', role: 'CONSUMER', profileId: 41 });
    vi.mocked(api.get).mockImplementation((path: string) => path === '/consumers/41'
      ? Promise.resolve({ data: { id: 41, name: 'Consumer One', email: 'buyer@example.invalid', phone: '5550000000', address: 'Farm Road', city: 'Hubballi' } }) as never
      : path === '/orders?consumerId=41'
        ? Promise.resolve({ data: [{ id: 94, consumerId: 41, status: 'PLACED', totalAmount: 15, deliveryAddress: 'Farm Road, Hubballi', rated: false, items: [{ productName: 'Merchi', quantity: 1, lineTotal: 15 }] }] }) as never
        : Promise.resolve({ data: [] }) as never);
    render(<MemoryRouter initialEntries={['/dashboard']}><App/></MemoryRouter>);
    expect(await screen.findByRole('heading', { name: 'Consumer Dashboard' })).toBeTruthy();
    expect(await screen.findByRole('heading', { name: 'Consumer One' })).toBeTruthy();
    expect(await screen.findByText('Order #94')).toBeTruthy();
    expect(screen.queryByLabelText('Delivery address')).toBeNull();
    expect(screen.queryByRole('button', { name: 'Save Profile & Address' })).toBeNull();
    expect(api.get).toHaveBeenCalledWith('/consumers/41');
    expect(api.get).toHaveBeenCalledWith('/orders?consumerId=41');
  });

  it('keeps the administrator account separate from the admin dashboard', async () => {
    vi.mocked(getTokenClaims).mockReturnValue({ sub: 'admin@example.invalid', role: 'ADMIN', profileId: 1 });
    render(<MemoryRouter initialEntries={['/account']}><App/></MemoryRouter>);
    expect(await screen.findByRole('heading', { name: 'My Account' })).toBeTruthy();
    expect(await screen.findAllByText('admin@example.invalid')).toHaveLength(2);
    expect(screen.queryByText('Orders')).toBeNull();
  });

  it('shows role-specific farmer navigation and keeps farmer pages distinct', async () => {
    vi.mocked(getTokenClaims).mockReturnValue({ sub: 'farmer@example.invalid', role: 'FARMER', profileId: 7 });
    render(<MemoryRouter initialEntries={['/farmer/listings']}><App/></MemoryRouter>);
    expect(await screen.findByRole('heading', { name: 'My Listings' })).toBeTruthy();
    expect(screen.getByRole('navigation', { name: 'Main navigation' }).textContent).toContain('Incoming Orders');
    expect(screen.getByRole('navigation', { name: 'Main navigation' }).textContent).toContain('My Account');
    expect(api.get).toHaveBeenCalledWith('/products?farmerId=7');
    expect(api.get).toHaveBeenCalledWith('/orders/farmer/7');
  });

  it('renders a not-found page instead of silently treating unknown paths as Marketplace', async () => {
    render(<MemoryRouter initialEntries={['/unsupported']}><App/></MemoryRouter>);
    expect(await screen.findByRole('heading', { name: /couldn.t find that page/i })).toBeTruthy();
    expect(screen.queryByPlaceholderText('Search produce or farmer...')).toBeNull();
  });
});
