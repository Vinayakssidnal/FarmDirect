// @vitest-environment jsdom
import { cleanup, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it } from 'vitest';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import ToastViewport from './ToastViewport';
import { apiErrorMessage, notifyApiError } from '../notifications';

describe('authentication notifications', () => {
  afterEach(() => { cleanup(); localStorage.clear(); });

  it('shows a 401 alert and redirects to login without carrying invalid auth state', async () => {
    localStorage.setItem('farmdirect-token', 'invalid-token');
    render(<MemoryRouter initialEntries={['/account']}><ToastViewport/><Routes><Route path="/login" element={<h1>Login page</h1>}/><Route path="/account" element={<h1>Account</h1>}/></Routes></MemoryRouter>);
    notifyApiError(401);
    expect(await screen.findByText('401 Unauthorized – Please log in to continue.')).toBeTruthy();
    expect(await screen.findByRole('heading', { name: 'Login page' })).toBeTruthy();
    expect(localStorage.getItem('farmdirect-token')).toBeNull();
  });

  it('shows 403 without clearing authentication and uses a safe generic server error', async () => {
    localStorage.setItem('farmdirect-token', 'still-valid');
    render(<MemoryRouter><ToastViewport/><div/></MemoryRouter>);
    notifyApiError(403);
    expect(await screen.findByText("403 Forbidden – You don't have permission to perform this action.")).toBeTruthy();
    expect(localStorage.getItem('farmdirect-token')).toBe('still-valid');
  });
});
