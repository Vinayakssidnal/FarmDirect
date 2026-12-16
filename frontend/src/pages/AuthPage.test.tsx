// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { api } from '../api';
import AuthPage from './AuthPage';
import ToastViewport from '../components/ToastViewport';

vi.mock('../api', () => ({ api: { post: vi.fn() }, getTokenClaims: vi.fn(() => null) }));

describe('authentication page', () => {
  afterEach(cleanup);

  beforeEach(() => {
    vi.resetAllMocks();
    localStorage.clear();
  });

  it('logs in with the gateway and returns to the requested protected page', async () => {
    vi.mocked(api.post).mockResolvedValueOnce({ data: { accessToken: 'login-jwt' } } as never);
    render(<MemoryRouter initialEntries={['/login?next=/account']}><ToastViewport/><Routes>
      <Route path="/login" element={<AuthPage mode="login"/>}/>
      <Route path="/account" element={<h1>Account dashboard</h1>}/>
    </Routes></MemoryRouter>);

    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'buyer@example.invalid' } });
    fireEvent.change(screen.getByLabelText('Password'), { target: { value: 'valid-password' } });
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }));

    expect(await screen.findByRole('heading', { name: 'Account dashboard' })).toBeTruthy();
    expect(api.post).toHaveBeenCalledWith('/auth/login', { email: 'buyer@example.invalid', password: 'valid-password' });
    expect(localStorage.getItem('farmdirect-token')).toBe('login-jwt');
    expect(await screen.findByText('Login successful')).toBeTruthy();
  });

  it('registers a consumer profile and links its service-owned profile ID', async () => {
    vi.mocked(api.post)
      .mockResolvedValueOnce({ data: { accessToken: 'registration-jwt' } } as never)
      .mockResolvedValueOnce({ data: { id: 41 } } as never)
      .mockResolvedValueOnce({ data: { accessToken: 'profile-linked-jwt' } } as never);
    render(<MemoryRouter initialEntries={['/register']}><Routes>
      <Route path="/register" element={<AuthPage mode="register"/>}/>
      <Route path="/" element={<h1>Marketplace</h1>}/>
    </Routes></MemoryRouter>);

    fireEvent.change(screen.getByLabelText('Full name'), { target: { value: 'Test Consumer' } });
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'buyer@example.invalid' } });
    fireEvent.change(screen.getByLabelText('Password'), { target: { value: 'valid-password' } });
    fireEvent.change(screen.getByLabelText('Phone (10 digits)'), { target: { value: '9876543210' } });
    fireEvent.change(screen.getByLabelText('Delivery address'), { target: { value: '12 Market Road' } });
    fireEvent.change(screen.getByLabelText('City'), { target: { value: 'Hubballi' } });
    fireEvent.click(screen.getByRole('button', { name: 'Create account' }));

    expect(await screen.findByRole('heading', { name: 'Marketplace' })).toBeTruthy();
    await waitFor(() => expect(api.post).toHaveBeenNthCalledWith(1, '/auth/register', {
      email: 'buyer@example.invalid', password: 'valid-password', role: 'CONSUMER',
    }));
    expect(api.post).toHaveBeenNthCalledWith(2, '/consumers', {
      name: 'Test Consumer', email: 'buyer@example.invalid', phone: '9876543210',
      address: '12 Market Road', city: 'Hubballi',
    });
    expect(api.post).toHaveBeenNthCalledWith(3, '/auth/profile', { profileId: 41 });
    expect(localStorage.getItem('farmdirect-token')).toBe('profile-linked-jwt');
  });
});
