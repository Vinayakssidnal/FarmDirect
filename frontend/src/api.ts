import axios from 'axios';
import { notifyApiError } from './notifications';

declare module 'axios' {
  export interface AxiosRequestConfig { anonymousDemoRequest?: boolean }
}

export const api = axios.create({ baseURL: import.meta.env.VITE_API_URL || '/api' });

export type TokenClaims = {
  sub: string;
  role: 'FARMER' | 'CONSUMER' | 'ADMIN';
  profileId?: number;
  exp?: number;
};

export function getTokenClaims(): TokenClaims | null {
  const token = localStorage.getItem('farmdirect-token');
  const payload = token?.split('.')[1];
  if (!payload) return null;

  try {
    const base64 = payload.replace(/-/g, '+').replace(/_/g, '/');
    const bytes = Uint8Array.from(atob(base64.padEnd(Math.ceil(base64.length / 4) * 4, '=')), char => char.charCodeAt(0));
    const claims = JSON.parse(new TextDecoder().decode(bytes)) as Partial<TokenClaims>;
    if (!claims.sub || !['FARMER', 'CONSUMER', 'ADMIN'].includes(claims.role || '')) return null;
    if (claims.exp !== undefined && claims.exp <= Date.now() / 1000) {
      localStorage.removeItem('farmdirect-token');
      return null;
    }
    return claims as TokenClaims;
  } catch {
    return null;
  }
}

api.interceptors.request.use(config => {
  if (config.anonymousDemoRequest) return config;
  const token = localStorage.getItem('farmdirect-token');
  if (token) config.headers.Authorization = `Bearer ${token}`;
  return config;
});
api.interceptors.response.use(response => response, error => {
  notifyApiError(error.response?.status as number | undefined, Boolean(error.config?.anonymousDemoRequest));
  return Promise.reject(error);
});
