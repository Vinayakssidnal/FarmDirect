// @vitest-environment jsdom
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { api } from '../api';
import ProductDetail from './ProductDetail';

vi.mock('../api', () => ({ api: { get: vi.fn() } }));

const product = {
  id: 'p-1',
  farmerId: 7,
  name: 'Fresh spinach',
  description: 'Tender leafy spinach from a small local farm.',
  category: 'VEGETABLES',
  farmerName: 'Anita',
  pricePerKg: 32,
  availableQty: 8,
  harvestDate: '2026-11-28',
  expiryDate: '2026-12-03',
  status: 'AVAILABLE',
};

describe('ProductDetail', () => {
  beforeEach(() => vi.resetAllMocks());

  it('loads live product and farmer details and adds the selected quantity', async () => {
    vi.mocked(api.get)
      .mockResolvedValueOnce({ data: product } as never)
      .mockResolvedValueOnce({ data: { name: 'Anita', village: 'Haliyal', district: 'Uttara Kannada', farmType: 'Organic', rating: 4.5, ratingCount: 6, verified: true } } as never);
    const onAdd = vi.fn();

    render(<MemoryRouter initialEntries={['/products/p-1']}><Routes>
      <Route path="/products/:id" element={<ProductDetail onAdd={onAdd}/>}/>
    </Routes></MemoryRouter>);

    expect(await screen.findByText('Fresh spinach')).toBeTruthy();
    expect(await screen.findByText('Tender leafy spinach from a small local farm.')).toBeTruthy();
    expect(await screen.findByText(/Haliyal · Organic/)).toBeTruthy();
    fireEvent.change(screen.getByLabelText('Quantity in kg'), { target: { value: '3' } });
    fireEvent.click(screen.getByRole('button', { name: 'Add to basket' }));

    await waitFor(() => expect(onAdd).toHaveBeenCalledWith(product, 3));
    expect(api.get).toHaveBeenNthCalledWith(1, '/products/p-1');
    expect(api.get).toHaveBeenNthCalledWith(2, '/farmers/7');
  });

  it('reports an unavailable product when the backend request fails', async () => {
    vi.mocked(api.get).mockRejectedValueOnce(new Error('not found'));
    render(<MemoryRouter initialEntries={['/products/missing']}><Routes>
      <Route path="/products/:id" element={<ProductDetail onAdd={vi.fn()}/>}/>
    </Routes></MemoryRouter>);

    expect(await screen.findByText('This product could not be found or loaded.')).toBeTruthy();
  });
});
