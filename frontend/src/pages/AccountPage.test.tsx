// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { MemoryRouter } from 'react-router-dom';
import { api, getTokenClaims } from '../api';
import AccountPage from './AccountPage';

vi.mock('../api', () => ({ api: { get: vi.fn(), put: vi.fn() }, getTokenClaims: vi.fn() }));

describe('dedicated account page', () => {
  afterEach(cleanup);
  beforeEach(() => {
    vi.resetAllMocks();
    vi.mocked(getTokenClaims).mockReturnValue({ sub: 'buyer@example.invalid', role: 'CONSUMER', profileId: 41 });
    vi.mocked(api.get).mockResolvedValue({ data: {
      id: 41, name: 'Ravi Consumer', email: 'buyer@example.invalid', phone: '5551000000', address: '12 Main Road', city: 'Haliyal',
    } } as never);
    vi.mocked(api.put).mockResolvedValue({ data: {
      id: 41, name: 'Ravi Consumer', email: 'buyer@example.invalid', phone: '5551000000', address: '34 Updated Road', city: 'Dharwad',
    } } as never);
  });

  it('loads and saves consumer profile and delivery fields without showing orders', async () => {
    render(<MemoryRouter><AccountPage /></MemoryRouter>);
    expect(await screen.findByDisplayValue('Ravi Consumer')).toBeTruthy();
    fireEvent.change(screen.getByLabelText('Delivery address'), { target: { value: '34 Updated Road' } });
    fireEvent.change(screen.getByLabelText('City'), { target: { value: 'Dharwad' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save Profile & Address' }));

    await waitFor(() => expect(api.put).toHaveBeenCalledWith('/consumers/41', expect.objectContaining({
      address: '34 Updated Road', city: 'Dharwad', email: 'buyer@example.invalid',
    })));
    expect(await screen.findByText('Profile and delivery address updated.')).toBeTruthy();
    expect(screen.queryByText('Order history')).toBeNull();
  });
});
