const TOKEN_KEY = 'aarogya_admin_jwt';
const USER_KEY = 'aarogya_admin_user';

let memToken: string | null = null;
let memUser: AuthUser | null = null;

export interface AuthUser {
  id: number;
  username: string;
  fullName: string;
  email?: string;
  role: 'SUPER_ADMIN' | 'HOSPITAL_ADMIN' | 'RECEPTIONIST' | 'SECURITY_AUDITOR' | string;
}

/**
 * Resolves '/api/...' relative to the current app directory so calls work
 * both directly at http://localhost:3000/admin/ AND behind any remote preview
 * proxy subpath (e.g. https://proxy/3000/admin/api/...).
 */
export function resolveApiUrl(path: string): string {
  const pathname = window.location.pathname;
  const dir = pathname.endsWith('/')
    ? pathname
    : `${pathname.slice(0, pathname.lastIndexOf('/') + 1)}`;
  const rel = path.startsWith('/') ? path.slice(1) : path;
  return `${dir}${rel}`;
}

export function getToken(): string | null {
  try {
    return window.localStorage.getItem(TOKEN_KEY) ?? memToken;
  } catch {
    return memToken;
  }
}

export function getUser(): AuthUser | null {
  try {
    const raw = window.localStorage.getItem(USER_KEY);
    return raw ? JSON.parse(raw) : memUser;
  } catch {
    return memUser;
  }
}

export function setSession(token: string, user: AuthUser) {
  memToken = token;
  memUser = user;
  try {
    window.localStorage.setItem(TOKEN_KEY, token);
    window.localStorage.setItem(USER_KEY, JSON.stringify(user));
  } catch {
    /* sandboxed iframe fallback uses in-memory state */
  }
}

export function clearSession() {
  memToken = null;
  memUser = null;
  try {
    window.localStorage.removeItem(TOKEN_KEY);
    window.localStorage.removeItem(USER_KEY);
  } catch {
    /* ignore */
  }
}

export async function apiFetch<T = any>(path: string, options: RequestInit = {}): Promise<T> {
  const token = getToken();
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    ...(options.headers as Record<string, string> | undefined),
  };
  if (token) {
    headers['Authorization'] = `Bearer ${token}`;
  }
  const url = path.startsWith('http') ? path : resolveApiUrl(path);
  const res = await fetch(url, { ...options, headers });
  if (res.status === 401) {
    clearSession();
    window.location.hash = '#/login';
    throw new Error('Session expired');
  }
  if (!res.ok) {
    let msg = `Request failed (${res.status})`;
    try {
      const err = await res.json();
      msg = err.message || err.error || msg;
    } catch {
      /* ignore */
    }
    throw new Error(msg);
  }
  return res.json();
}

export function subscribeEvents(
  onEvent: (event: any) => void,
  onStatus?: (connected: boolean) => void
): () => void {
  const token = getToken();
  if (!token) {
    onStatus?.(false);
    return () => {};
  }
  let es: EventSource | null = null;
  try {
    const streamUrl = resolveApiUrl(`/api/events/stream?token=${encodeURIComponent(token)}`);
    es = new EventSource(streamUrl);
    es.onopen = () => onStatus?.(true);
    es.onerror = () => onStatus?.(false);
    const names = [
      'TOKEN_BOOKED',
      'TOKEN_CANCELLED',
      'TOKEN_UPDATED',
      'PATIENT_REGISTERED',
      'IVR_CALL_UPDATED',
      'SMS_SENT',
      'SECURITY_EVENT',
    ];
    names.forEach((n) => {
      es!.addEventListener(n, (e: MessageEvent) => {
        try {
          onEvent(JSON.parse(e.data));
        } catch {
          /* ignore */
        }
      });
    });
  } catch {
    onStatus?.(false);
  }
  return () => {
    es?.close();
    onStatus?.(false);
  };
}

export function fmtDateTime(iso?: string | null) {
  if (!iso) return '—';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  return d.toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' });
}
