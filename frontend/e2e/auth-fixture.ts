import { expect, type BrowserContext, type Page, type Route } from '@playwright/test';

// Disposable browser-test values. They are not deployed accounts or credentials.
export const FIXTURE_USERNAME = 'browseradmin';
export const FIXTURE_PASSWORD = 'Browser fixture passphrase 2026!';
export const FIXTURE_USER = {
  id: 7,
  username: FIXTURE_USERNAME,
  displayName: 'Browser test administrator',
  role: 'ADMIN',
  permissions: ['users:read', 'products:read'],
  shopId: 3,
  mustChangePassword: false,
};

interface FixtureOptions {
  role?: 'ADMIN' | 'MANAGER' | 'CASHIER';
  permissions?: string[];
  forcedPassword?: boolean;
  refreshFailure?: 'unavailable' | 'network';
  logoutFailure?: 'network';
  logoutCsrfFailures?: number;
  refreshDelayMs?: number;
}

/**
 * A browser contract double, not a replacement for Spring/MySQL integration tests.
 * Browser cookies remain HttpOnly; no production storage or test hooks are added.
 */
export async function installAuthFixture(context: BrowserContext, options: FixtureOptions = {}) {
  const counts: Record<string, number> = {};
  const csrfValues = new Set<string>();
  const accessTokens = new Set<string>();
  let sequence = 0;
  let refreshCookie = '';
  let active = false;
  let concurrentRefresh = 0;
  let maxConcurrentRefresh = 0;
  let csrfFailures = options.logoutCsrfFailures ?? 0;
  let logoutNetworkFailure = options.logoutFailure === 'network';
  let password = FIXTURE_PASSWORD;
  const user = { ...FIXTURE_USER, role: options.role ?? FIXTURE_USER.role,
    permissions: options.permissions ?? FIXTURE_USER.permissions,
    mustChangePassword: options.forcedPassword ?? false };

  const cookie = (name: string, value: string) => ({
    name,
    value,
    domain: 'localhost',
    path: '/api/v1/auth',
    httpOnly: true,
    secure: false,
    sameSite: 'Strict' as const,
  });
  const nextAccess = () => {
    const accessToken = `browser-fixture-access-${++sequence}`;
    accessTokens.add(accessToken);
    return {
      accessToken,
      tokenType: 'Bearer',
      expiresIn: 900,
      expiresAt: new Date(Date.now() + 900_000).toISOString(),
    };
  };
  const success = (route: Route, data: unknown) => route.fulfill({
    status: 200,
    contentType: 'application/json',
    headers: { 'Cache-Control': 'no-store' },
    body: JSON.stringify({ success: true, message: 'Browser fixture response.', data,
      timestamp: new Date().toISOString() }),
  });
  const failure = (route: Route, status: number, code: string) => route.fulfill({
    status,
    contentType: 'application/json',
    headers: { 'Cache-Control': 'no-store' },
    body: JSON.stringify({ success: false, code, message: 'Browser fixture rejection.',
      errors: [], correlationId: '00000000-0000-4000-8000-000000000001', timestamp: new Date().toISOString() }),
  });
  const seedSession = async () => {
    active = true;
    refreshCookie = `browser-fixture-refresh-${++sequence}`;
    await context.addCookies([cookie('refresh_token', refreshCookie)]);
  };
  const clearSession = async () => {
    active = false;
    refreshCookie = '';
    accessTokens.clear();
    csrfValues.clear();
    await context.clearCookies({ name: /^(refresh_token|electromart_csrf_session)$/ });
  };

  await context.route('**/api/v1/auth/**', async route => {
    const request = route.request();
    const action = new URL(request.url()).pathname.split('/').at(-1)!;
    counts[action] = (counts[action] ?? 0) + 1;
    const headers = await request.allHeaders();
    const cookieHeader = headers['cookie'] ?? '';
    const hasCookie = (name: string, value: string) => cookieHeader.split(';').some(
      part => part.trim() === `${name}=${value}`);

    if (action === 'csrf' && request.method() === 'GET') {
      const token = `browser-fixture-csrf-${++sequence}`;
      csrfValues.add(token);
      await context.addCookies([cookie('electromart_csrf_session', 'browser-fixture-csrf-session')]);
      return success(route, { token, headerName: 'X-CSRF-Token' });
    }

    if (['login', 'refresh', 'logout'].includes(action)) {
      if (!csrfValues.has(headers['x-csrf-token'] ?? '') ||
          !hasCookie('electromart_csrf_session', 'browser-fixture-csrf-session')) {
        return failure(route, 403, 'CSRF_INVALID');
      }
      if (action === 'logout' && csrfFailures > 0) {
        csrfFailures--;
        csrfValues.clear();
        await context.clearCookies({ name: 'electromart_csrf_session' });
        return failure(route, 403, 'CSRF_INVALID');
      }
    }

    if (action === 'login') {
      if (active && hasCookie('refresh_token', refreshCookie)) {
        return failure(route, 409, 'AUTH_SESSION_EXISTS');
      }
      const input = request.postDataJSON();
      if (input?.username !== FIXTURE_USERNAME || input?.password !== password) {
        return failure(route, 401, 'INVALID_CREDENTIALS');
      }
      await seedSession();
      csrfValues.clear();
      await context.clearCookies({ name: 'electromart_csrf_session' });
      return success(route, nextAccess());
    }

    if (action === 'refresh') {
      if (options.refreshFailure === 'network') return route.abort('failed');
      if (options.refreshFailure === 'unavailable') return failure(route, 503, 'AUTH_STORE_UNAVAILABLE');
      if (!active || !hasCookie('refresh_token', refreshCookie)) {
        return failure(route, 401, 'INVALID_SESSION');
      }
      if (user.mustChangePassword) return failure(route, 403, 'PASSWORD_CHANGE_REQUIRED');
      concurrentRefresh++;
      maxConcurrentRefresh = Math.max(maxConcurrentRefresh, concurrentRefresh);
      try {
        if (options.refreshDelayMs) await new Promise(resolve => setTimeout(resolve, options.refreshDelayMs));
        // Rotation uses the response cookie, as the real backend does.
        await seedSession();
        return await success(route, nextAccess());
      } finally {
        concurrentRefresh--;
      }
    }

    if (action === 'logout') {
      if (logoutNetworkFailure) return route.abort('failed');
      await clearSession();
      return success(route, {});
    }

    const presented = (headers['authorization'] ?? '').replace(/^Bearer /, '');
    if (!active || !accessTokens.has(presented)) return failure(route, 401, 'INVALID_SESSION');
    if (action === 'me') return success(route, user);
    if (action === 'logout-all') {
      await clearSession();
      return success(route, {});
    }
    if (action === 'change-password') {
      const input = request.postDataJSON();
      if (input?.currentPassword !== password) return failure(route, 401, 'INVALID_CREDENTIALS');
      password = input.newPassword;
      user.mustChangePassword = false;
      await clearSession();
      return success(route, {});
    }
    return failure(route, 404, 'NOT_FOUND');
  });

  return {
    counts,
    seedSession,
    maxConcurrentRefresh: () => maxConcurrentRefresh,
    allowLogout: () => { logoutNetworkFailure = false; },
  };
}

export async function signIn(page: Page, username = FIXTURE_USERNAME, password = FIXTURE_PASSWORD) {
  await page.getByLabel('Username', { exact: true }).fill(username);
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
}

export async function expectNoPersistentCredentials(page: Page) {
  const storage = await page.evaluate(async () => ({
    local: Object.keys(localStorage),
    session: Object.keys(sessionStorage),
    databases: typeof indexedDB.databases === 'function' ? (await indexedDB.databases()).length : 0,
    caches: typeof caches !== 'undefined' ? await caches.keys() : [],
    readableAuthCookie: /(?:^|;\s*)(?:refresh_token|electromart_csrf_session)=/.test(document.cookie),
  }));
  expect(storage).toEqual({ local: [], session: [], databases: 0, caches: [], readableAuthCookie: false });
}
