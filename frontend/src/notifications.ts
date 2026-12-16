export type AppNotice = { id: number; kind: 'success' | 'error'; message: string; redirectToLogin?: boolean };

let nextId = 1;
const listeners = new Set<(notice: AppNotice) => void>();
let lastNotice = '';
let lastAt = 0;

export function notify(message: string, kind: AppNotice['kind'] = 'error', redirectToLogin = true) {
  const key = `${kind}:${message}`;
  const now = Date.now();
  if (key === lastNotice && now - lastAt < 1200) return;
  lastNotice = key;
  lastAt = now;
  const notice = { id: nextId++, kind, message, redirectToLogin };
  listeners.forEach(listener => listener(notice));
}

export function subscribeNotices(listener: (notice: AppNotice) => void) {
  listeners.add(listener);
  return () => { listeners.delete(listener); };
}

export function apiErrorMessage(status?: number): string {
  if (status === 401) return '401 Unauthorized – Please log in to continue.';
  if (status === 403) return "403 Forbidden – You don't have permission to perform this action.";
  if (status && status >= 500) return 'The service is temporarily unavailable. Please try again.';
  return 'The request could not be completed. Please check your input and try again.';
}

export function notifyApiError(status?: number, intentionalAnonymousRequest = false) {
  if (status !== 401 && status !== 403) return;
  if (status === 401 && !intentionalAnonymousRequest) localStorage.removeItem('farmdirect-token');
  notify(apiErrorMessage(status), 'error', !intentionalAnonymousRequest);
}
