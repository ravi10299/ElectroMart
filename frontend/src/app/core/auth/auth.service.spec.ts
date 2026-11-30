import { TestBed } from '@angular/core/testing';
import { HttpClient, provideHttpClient, withInterceptors, withNoXsrfProtection } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { firstValueFrom } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AUTH_BROWSER, AuthCoordinator, AuthEvent } from './auth-coordinator';
import { AuthService } from './auth.service';
import { AuthProblem } from './auth.models';
import { authInterceptor } from './auth.interceptor';

class TestCoordinator {
  supported = true;
  private queue: Promise<unknown> = Promise.resolve();
  private listener: ((event: AuthEvent) => void) | undefined;
  broadcast = vi.fn();
  subscribe(listener: (event: AuthEvent) => void): () => void {
    this.listener = listener;
    return () => { this.listener = undefined; };
  }
  exclusive<T>(work: () => Promise<T>): Promise<T> {
    const next = this.queue.then(work);
    this.queue = next.catch(() => undefined);
    return next;
  }
  emit(event: AuthEvent): void { this.listener?.(event); }
}

const envelope = <T>(data: T) => ({ success: true, data, message: 'Test response', timestamp: '2026-11-30T12:00:00Z' });
const access = (token = 'test-access-one') => ({
  accessToken: token, tokenType: 'Bearer', expiresIn: 900, expiresAt: new Date(Date.now() + 900_000).toISOString(),
});
const user = { id: 1, username: 'staff', displayName: 'Test Staff', role: 'ADMIN', permissions: ['PRODUCT_READ'], shopId: 1, mustChangePassword: false };
const csrf = { token: 'test-csrf-value', headerName: 'X-CSRF-Token' };
const tick = async () => { for (let index = 0; index < 12; index++) await Promise.resolve(); };

describe('AuthService credential lifecycle and HTTP boundary', () => {
  let auth: AuthService;
  let http: HttpTestingController;
  let client: HttpClient;
  let coordinator: TestCoordinator;

  beforeEach(() => {
    coordinator = new TestCoordinator();
    TestBed.configureTestingModule({ providers: [
      provideHttpClient(withInterceptors([authInterceptor]), withNoXsrfProtection()),
      provideHttpClientTesting(),
      { provide: AuthCoordinator, useValue: coordinator },
      { provide: AUTH_BROWSER, useValue: { origin: 'http://localhost:4200', secureContext: true } },
    ] });
    auth = TestBed.inject(AuthService);
    http = TestBed.inject(HttpTestingController);
    client = TestBed.inject(HttpClient);
  });

  afterEach(() => {
    http.verify();
    vi.restoreAllMocks();
  });

  async function bootstrapCsrf(): Promise<void> {
    await tick();
    const request = http.expectOne('/api/v1/auth/csrf');
    expect(request.request.cache).toBe('no-store');
    expect(request.request.withCredentials).toBe(true);
    request.flush(envelope(csrf));
    await tick();
  }

  async function signedIn(requiredChange = false): Promise<void> {
    const signingIn = auth.login('staff', 'a-test-passphrase');
    await bootstrapCsrf();
    const login = http.expectOne('/api/v1/auth/login');
    expect(login.request.headers.get('X-CSRF-Token')).toBe(csrf.token);
    expect(login.request.headers.has('Authorization')).toBe(false);
    login.flush(envelope(access()));
    await tick();
    const me = http.expectOne('/api/v1/auth/me');
    expect(me.request.headers.get('Authorization')).toBe('Bearer test-access-one');
    me.flush(envelope({ ...user, mustChangePassword: requiredChange }));
    await signingIn;
  }

  it('bootstraps and restores only once for concurrent startup callers', async () => {
    const first = auth.initialize();
    const second = auth.initialize();
    expect(first).toBe(second);
    await bootstrapCsrf();
    http.expectOne('/api/v1/auth/refresh').flush({ code: 'UNAUTHENTICATED' }, { status: 401, statusText: 'Unauthorized' });
    await Promise.all([first, second]);
    expect(auth.state()).toBe('anonymous');
    expect(auth.user()).toBeNull();
    http.expectNone('/api/v1/auth/logout');
  });

  it('keeps credentials in memory and restricts bearer attachment to the exact API origin/path', async () => {
    const localStorageSpy = vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => { throw new Error('Persistent writes forbidden'); });
    await signedIn();
    expect(auth.user()?.username).toBe('staff');
    expect(auth.accessTokenFor('http://localhost:4200/api/v1/products')).toBe('test-access-one');
    for (const url of ['https://other.test/api/v1/products', 'http://localhost:4201/api/v1/products',
      '/assets/api/v1/icon.svg', '/api/v10/products', '//other.test/api/v1/products',
      'http://localhost:4200.evil.test/api/v1/products', '/api/v1/../outside', '/api/v1/auth/login']) {
      expect(auth.accessTokenFor(url)).toBeNull();
    }
    const foreign = firstValueFrom(client.get('https://other.test/api/v1/products'));
    const request = http.expectOne('https://other.test/api/v1/products');
    expect(request.request.headers.has('Authorization')).toBe(false);
    expect(request.request.headers.has('X-CSRF-Token')).toBe(false);
    request.flush({});
    await foreign;
    expect(localStorageSpy).not.toHaveBeenCalled();
  });

  it('rebootstraps and retries CSRF rejection exactly once', async () => {
    const attempt = auth.login('staff', 'a-test-passphrase').catch((error: unknown) => error);
    await bootstrapCsrf();
    http.expectOne('/api/v1/auth/login').flush({ code: 'CSRF_INVALID' }, { status: 403, statusText: 'Forbidden' });
    await bootstrapCsrf();
    http.expectOne('/api/v1/auth/login').flush({ code: 'CSRF_INVALID' }, { status: 403, statusText: 'Forbidden' });
    expect(await attempt).toMatchObject({ code: 'CSRF_INVALID' });
    expect(auth.state()).toBe('anonymous');
    http.expectNone('/api/v1/auth/csrf');
  });

  it('rejects a late refresh after logout starts and then revokes the cookie session', async () => {
    await signedIn();
    const renewal = auth.recoverAfterUnauthorized('test-access-one', auth.requestGeneration()).catch((error: unknown) => error);
    await bootstrapCsrf();
    const refresh = http.expectOne('/api/v1/auth/refresh');
    const logout = auth.logout();
    expect(auth.user()).toBeNull();
    expect(auth.accessTokenFor('/api/v1/products')).toBeNull();
    refresh.flush(envelope(access('late-token')));
    await bootstrapCsrf();
    http.expectNone('/api/v1/auth/me');
    http.expectOne('/api/v1/auth/logout').flush(envelope({}));
    await logout;
    expect(await renewal).toMatchObject({ code: 'SESSION_CHANGED' });
    expect(auth.state()).toBe('anonymous');
    expect(auth.user()).toBeNull();
    expect(coordinator.broadcast).toHaveBeenLastCalledWith({ type: 'signed-out', cleanupRequired: false });
  });

  it('treats503 as availability failure without automatic refresh or logout', async () => {
    await signedIn();
    const renewal = auth.recoverAfterUnauthorized('test-access-one', auth.requestGeneration()).catch((error: unknown) => error);
    await bootstrapCsrf();
    http.expectOne('/api/v1/auth/refresh').flush({ code: 'AUTH_STORE_UNAVAILABLE', message: 'private SQL details' }, { status: 503, statusText: 'Unavailable' });
    expect(await renewal).toMatchObject({ code: 'AUTH_STORE_UNAVAILABLE', status: 503 });
    expect(auth.state()).toBe('unavailable');
    expect(auth.notice()).not.toContain('SQL');
    http.expectNone('/api/v1/auth/refresh');
    http.expectNone('/api/v1/auth/logout');
  });

  it('does not repeat an ambiguous refresh, even after an explicit resume request', async () => {
    await signedIn();
    const renewal = auth.recoverAfterUnauthorized('test-access-one', auth.requestGeneration()).catch((error: unknown) => error);
    await bootstrapCsrf();
    http.expectOne('/api/v1/auth/refresh').error(new ProgressEvent('error'));
    expect(await renewal).toMatchObject({ code: 'SESSION_UNCONFIRMED' });
    await expect(auth.resume()).rejects.toMatchObject({ code: 'SESSION_UNCONFIRMED' });
    expect(auth.user()).toBeNull();
    http.expectNone('/api/v1/auth/refresh');
    expect(coordinator.broadcast).toHaveBeenLastCalledWith({ type: 'signed-out', cleanupRequired: true });
  });

  it('requires cleanup when a login response is lost after the request was sent', async () => {
    const signingIn = auth.login('staff', 'a-test-passphrase').catch((error: unknown) => error);
    await bootstrapCsrf();
    http.expectOne('/api/v1/auth/login').error(new ProgressEvent('error'));
    expect(await signingIn).toMatchObject({ code: 'SESSION_UNCONFIRMED' });
    expect(auth.needsCleanup()).toBe(true);
    expect(auth.user()).toBeNull();
    await expect(auth.login('staff', 'a-test-passphrase')).rejects.toMatchObject({ code: 'SESSION_UNCONFIRMED' });
    http.expectNone('/api/v1/auth/login');
    http.expectNone('/api/v1/auth/refresh');
  });

  it('clears the active cookie before requesting a forced-password login', async () => {
    const initialized = auth.initialize();
    await bootstrapCsrf();
    http.expectOne('/api/v1/auth/refresh').flush({ code: 'PASSWORD_CHANGE_REQUIRED' }, { status: 403, statusText: 'Forbidden' });
    await bootstrapCsrf();
    http.expectOne('/api/v1/auth/logout').flush(envelope({}));
    await initialized;
    expect(auth.state()).toBe('anonymous');
    expect(auth.notice()).toContain('current password');
    expect(auth.notice()).toContain('new password');
    http.expectNone('/api/v1/auth/refresh');
  });

  it('preserves the valid session when the current password is incorrect', async () => {
    await signedIn();
    const changing = auth.changePassword('wrong-current', 'a-different-passphrase').catch((error: unknown) => error);
    await tick();
    const request = http.expectOne('/api/v1/auth/change-password');
    expect(request.request.headers.get('Authorization')).toBe('Bearer test-access-one');
    request.flush({ code: 'INVALID_CREDENTIALS' }, { status: 401, statusText: 'Unauthorized' });
    expect(await changing).toMatchObject({ message: 'The current password is incorrect.' });
    expect(auth.state()).toBe('authenticated');
    expect(auth.user()?.username).toBe('staff');
    http.expectNone('/api/v1/auth/refresh');
  });

  it('clears credentials and broadcasts logout after a successful password change', async () => {
    await signedIn(true);
    const changing = auth.changePassword('a-test-passphrase', 'a-different-passphrase');
    await tick();
    http.expectOne('/api/v1/auth/change-password').flush(envelope({}));
    await changing;
    expect(auth.state()).toBe('anonymous');
    expect(auth.user()).toBeNull();
    expect(auth.notice()).toContain('new password');
    expect(coordinator.broadcast).toHaveBeenLastCalledWith({ type: 'signed-out', cleanupRequired: false });
  });

  it('does not repeat an uncertain password change or keep an apparently authenticated page', async () => {
    await signedIn();
    const changing = auth.changePassword('a-test-passphrase', 'a-different-passphrase').catch((error: unknown) => error);
    await tick();
    http.expectOne('/api/v1/auth/change-password').error(new ProgressEvent('error'));
    expect(await changing).toMatchObject({ code: 'SESSION_UNCONFIRMED' });
    expect(auth.needsCleanup()).toBe(true);
    expect(auth.state()).toBe('unavailable');
    expect(auth.user()).toBeNull();
    http.expectNone('/api/v1/auth/change-password');
    http.expectNone('/api/v1/auth/refresh');
  });

  it('cleans up an active forced-change cookie if the change-password bearer has expired', async () => {
    await signedIn(true);
    const changing = auth.changePassword('a-test-passphrase', 'a-different-passphrase').catch((error: unknown) => error);
    await tick();
    http.expectOne('/api/v1/auth/change-password').flush({ code: 'UNAUTHENTICATED' }, { status: 401, statusText: 'Unauthorized' });
    await bootstrapCsrf();
    http.expectOne('/api/v1/auth/logout').flush(envelope({}));
    expect(await changing).toMatchObject({ code: 'UNAUTHENTICATED' });
    expect(auth.needsCleanup()).toBe(false);
    expect(auth.state()).toBe('anonymous');
    expect(auth.notice()).toContain('current password');
    http.expectNone('/api/v1/auth/change-password');
    http.expectNone('/api/v1/auth/refresh');
  });

  it('surfaces an existing-browser session without silently switching accounts', async () => {
    const signingIn = auth.login('staff', 'a-test-passphrase').catch((error: unknown) => error);
    await bootstrapCsrf();
    http.expectOne('/api/v1/auth/login').flush({ code: 'AUTH_SESSION_EXISTS' }, { status: 409, statusText: 'Conflict' });
    expect(await signingIn).toMatchObject({ code: 'AUTH_SESSION_EXISTS' });
    expect(auth.notice()).toContain('Continue that session');
    http.expectNone('/api/v1/auth/refresh');
  });

  it('shares one refresh between concurrent failed reads and retries each read only once', async () => {
    await signedIn();
    const first = firstValueFrom(client.get('/api/v1/products'));
    const second = firstValueFrom(client.get('/api/v1/categories'));
    http.expectOne('/api/v1/products').flush({}, { status: 401, statusText: 'Unauthorized' });
    http.expectOne('/api/v1/categories').flush({}, { status: 401, statusText: 'Unauthorized' });
    await bootstrapCsrf();
    http.expectOne('/api/v1/auth/refresh').flush(envelope(access('renewed-token')));
    await tick();
    http.expectOne('/api/v1/auth/me').flush(envelope(user));
    await tick();
    for (const url of ['/api/v1/products', '/api/v1/categories']) {
      const request = http.expectOne(url);
      expect(request.request.headers.get('Authorization')).toBe('Bearer renewed-token');
      request.flush({ rows: [] });
    }
    await Promise.all([first, second]);
    http.expectNone('/api/v1/auth/refresh');
  });

  it('never replays a write after401', async () => {
    await signedIn();
    const writing = firstValueFrom(client.post('/api/v1/sales', {})).catch((error: unknown) => error);
    http.expectOne('/api/v1/sales').flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(await writing).toMatchObject({ status: 401 });
    expect(auth.state()).toBe('anonymous');
    http.expectNone('/api/v1/auth/refresh');
    http.expectNone('/api/v1/sales');
  });

  it('ends the session after the sole protected-read retry also receives401', async () => {
    await signedIn();
    const reading = firstValueFrom(client.get('/api/v1/products')).catch((error: unknown) => error);
    http.expectOne('/api/v1/products').flush({}, { status: 401, statusText: 'Unauthorized' });
    await bootstrapCsrf();
    http.expectOne('/api/v1/auth/refresh').flush(envelope(access('renewed-token')));
    await tick();
    http.expectOne('/api/v1/auth/me').flush(envelope(user));
    await tick();
    http.expectOne('/api/v1/products').flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(await reading).toMatchObject({ status: 401 });
    expect(auth.state()).toBe('anonymous');
    http.expectNone('/api/v1/auth/refresh');
    http.expectNone('/api/v1/products');
  });

  it('does not refresh or log out on permission403 or store503 from a protected read', async () => {
    await signedIn();
    for (const status of [403, 503]) {
      const reading = firstValueFrom(client.get('/api/v1/products')).catch((error: unknown) => error);
      http.expectOne('/api/v1/products').flush({}, { status, statusText: 'Rejected' });
      expect(await reading).toMatchObject({ status });
      expect(auth.state()).toBe('authenticated');
    }
    http.expectNone('/api/v1/auth/refresh');
  });

  it.each([200, 401])('discards a late account-A read with status%i after switching to accountB', async (status) => {
    await signedIn();
    const oldRead = firstValueFrom(client.get('/api/v1/products')).catch((error: unknown) => error);
    const oldRequest = http.expectOne('/api/v1/products');
    expect(oldRequest.request.headers.get('Authorization')).toBe('Bearer test-access-one');

    const signingOut = auth.logout();
    await bootstrapCsrf();
    http.expectOne('/api/v1/auth/logout').flush(envelope({}));
    await signingOut;
    const signingIn = auth.login('other-staff', 'a-different-passphrase');
    await bootstrapCsrf();
    http.expectOne('/api/v1/auth/login').flush(envelope(access('account-b-token')));
    await tick();
    http.expectOne('/api/v1/auth/me').flush(envelope({ ...user, id: 2, username: 'other-staff' }));
    await signingIn;

    oldRequest.flush({ rows: ['old-account-data'] }, { status, statusText: status === 200 ? 'OK' : 'Unauthorized' });
    expect(await oldRead).toMatchObject({ code: 'SESSION_CHANGED' });
    expect(auth.user()?.username).toBe('other-staff');
    expect(auth.accessTokenFor('/api/v1/products')).toBe('account-b-token');
    expect(auth.state()).toBe('authenticated');
    http.expectNone('/api/v1/products');
    http.expectNone('/api/v1/auth/refresh');
  });

  it('discards a login result if another tab changes the account beforeme completes', async () => {
    const signingIn = auth.login('staff', 'a-test-passphrase').catch((error: unknown) => error);
    await bootstrapCsrf();
    http.expectOne('/api/v1/auth/login').flush(envelope(access()));
    await tick();
    const me = http.expectOne('/api/v1/auth/me');
    coordinator.emit({ type: 'account-changed' });
    me.flush(envelope(user));
    expect(await signingIn).toMatchObject({ code: 'SESSION_CHANGED' });
    expect(auth.user()).toBeNull();
    expect(auth.state()).toBe('anonymous');
    expect(auth.accessTokenFor('/api/v1/products')).toBeNull();
  });

  it('clears memory but reports unconfirmed server logout on a network failure', async () => {
    await signedIn();
    const signingOut = auth.logout().catch((error: unknown) => error);
    expect(auth.user()).toBeNull();
    await bootstrapCsrf();
    http.expectOne('/api/v1/auth/logout').error(new ProgressEvent('error'));
    expect(await signingOut).toMatchObject({ status: 0 });
    expect(auth.notice()).toContain('server sign-out could not be confirmed');
    await expect(auth.resume()).rejects.toMatchObject({ code: 'SESSION_UNCONFIRMED' });
  });

  it('blocks sign-in when safe cross-tab coordination is unavailable', async () => {
    coordinator.supported = false;
    await auth.initialize();
    expect(auth.state()).toBe('blocked');
    expect(auth.notice()).toContain('browser');
    http.expectNone('/api/v1/auth/csrf');
  });

  it('leaves the startup spinner when waiting for another tab times out', async () => {
    vi.spyOn(coordinator, 'exclusive').mockRejectedValueOnce(new AuthProblem('AUTH_BUSY', 'Another tab is finishing sign-in.'));
    await auth.initialize();
    expect(auth.state()).toBe('anonymous');
    expect(auth.notice()).toContain('Another tab');
    http.expectNone('/api/v1/auth/csrf');
  });
});
