import { DestroyRef, Injectable, inject, signal } from '@angular/core';
import { HttpBackend, HttpClient, HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { TimeoutError, firstValueFrom, timeout } from 'rxjs';
import { AUTH_BROWSER, AuthCoordinator } from './auth-coordinator';
import { AccessCredentials, ApiEnvelope, AuthProblem, AuthState, AuthUser, CsrfValue } from './auth.models';

const AUTH_PATH = '/api/v1/auth';
const PUBLIC_AUTH_PATHS = new Set(['/csrf', '/login', '/refresh', '/logout'].map((path) => AUTH_PATH + path));
const UNCONFIRMED = 'The session request could not be confirmed. Sign out to clear this browser session before signing in again.';
const SIGNED_OUT_UNCONFIRMED = 'You are signed out on this page, but server sign-out could not be confirmed. Reconnect and choose Sign out again.';

/** Only this in-memory service handles access/CSRF credentials. Refresh stays HttpOnly. */
@Injectable({ providedIn: 'root' })
export class AuthService {
  // Deliberately bypass the interceptor for auth operations to prevent refresh recursion.
  private readonly http = new HttpClient(inject(HttpBackend));
  private readonly coordinator = inject(AuthCoordinator);
  private readonly browser = inject(AUTH_BROWSER);
  private readonly stateValue = signal<AuthState>('initializing');
  private readonly userValue = signal<AuthUser | null>(null);
  private readonly noticeValue = signal<string | null>(null);
  private readonly cleanupValue = signal(false);
  readonly state = this.stateValue.asReadonly();
  readonly user = this.userValue.asReadonly();
  readonly notice = this.noticeValue.asReadonly();
  readonly needsCleanup = this.cleanupValue.asReadonly();

  private access: string | null = null;
  private csrf: CsrfValue | null = null;
  private generation = 0;
  private get cleanupRequired(): boolean { return this.cleanupValue(); }
  private set cleanupRequired(value: boolean) { this.cleanupValue.set(value); }
  private initialization: Promise<void> | undefined;
  private refreshing: Promise<void> | undefined;

  constructor() {
    const unsubscribe = this.coordinator.subscribe((event) => {
      this.invalidate();
      this.cleanupRequired = event.type === 'signed-out' && event.cleanupRequired;
      this.stateValue.set('anonymous');
      this.noticeValue.set(event.type === 'account-changed'
        ? 'The account changed in another tab. Continue that session or sign in again.'
        : event.cleanupRequired
          ? 'Another tab is signing out or clearing an unconfirmed session. Finish sign-out before signing in again.'
          : 'You were signed out in another ElectroMart tab.');
    });
    inject(DestroyRef).onDestroy(unsubscribe);
  }

  initialize(): Promise<void> {
    this.initialization ??= this.restore().catch(() => undefined);
    return this.initialization;
  }

  /** Explicit restore action. An ambiguous refresh must be cleaned up, never replayed. */
  resume(): Promise<void> {
    return this.restore();
  }

  async login(username: string, password: string): Promise<void> {
    this.requireBrowser();
    this.requireCleanSession();
    this.invalidate();
    const generation = this.generation;
    this.noticeValue.set(null);
    this.stateValue.set('initializing');
    try {
      await this.coordinator.exclusive(async () => {
        this.assertGeneration(generation);
        const credentials = await this.cookiePost<AccessCredentials>('/login', { username, password }, generation);
        this.assertGeneration(generation);
        this.csrf = null; // Successful login invalidates the old synchronizer session.
        this.acceptCredentials(credentials);
        this.coordinator.broadcast({ type: 'account-changed' });
        await this.loadUser(generation);
        this.noticeValue.set(null);
      });
    } catch (error) {
      let problem = this.problem(error, 'login');
      if (generation === this.generation) {
        this.clearMemory();
        if (problem.status === 0 && !['SESSION_CHANGED', 'AUTH_BUSY', 'BROWSER_UNSUPPORTED'].includes(problem.code)) {
          this.cleanupRequired = true;
          problem = new AuthProblem('SESSION_UNCONFIRMED',
            'Sign-in could not be confirmed. Sign out to clear this browser session before signing in again.');
          this.coordinator.broadcast({ type: 'signed-out', cleanupRequired: true });
        }
        this.stateValue.set(problem.status === 503 || problem.status === 0 ? 'unavailable' : 'anonymous');
        this.noticeValue.set(['AUTH_SESSION_EXISTS', 'SESSION_UNCONFIRMED'].includes(problem.code) ? problem.message : null);
      }
      throw problem;
    }
  }

  /** Local invalidation happens before waiting for another tab's in-flight refresh. */
  async logout(all = false): Promise<void> {
    const bearer = this.access;
    this.invalidate();
    this.cleanupRequired = true;
    const generation = this.generation;
    this.stateValue.set('anonymous');
    this.noticeValue.set('Signing out…');
    this.coordinator.broadcast({ type: 'signed-out', cleanupRequired: true });
    try {
      this.requireBrowser();
      await this.coordinator.exclusive(async () => {
        this.assertGeneration(generation);
        if (all) {
          if (!bearer) throw new AuthProblem('UNAUTHENTICATED', 'Sign in again before signing out all devices.', 401);
          await this.request<Record<string, never>>('POST', '/logout-all', {}, bearer);
        } else {
          await this.cookiePost<Record<string, never>>('/logout', {}, generation);
        }
        this.assertGeneration(generation);
        this.clearMemory();
        this.cleanupRequired = false;
        this.noticeValue.set(all ? 'All your sessions were signed out.' : 'You have signed out.');
        this.coordinator.broadcast({ type: 'signed-out', cleanupRequired: false });
      });
    } catch (error) {
      const problem = this.problem(error);
      if (generation === this.generation) {
        this.clearMemory();
        this.stateValue.set(problem.code === 'BROWSER_UNSUPPORTED' ? 'blocked' : 'anonymous');
        this.noticeValue.set(SIGNED_OUT_UNCONFIRMED);
      }
      throw new AuthProblem(problem.code, SIGNED_OUT_UNCONFIRMED, problem.status);
    }
  }

  async changePassword(currentPassword: string, newPassword: string): Promise<void> {
    this.requireBrowser();
    const generation = this.generation;
    const bearer = this.access;
    const mustChangePassword = this.user()?.mustChangePassword === true;
    if (!bearer || !this.user()) {
      throw new AuthProblem('UNAUTHENTICATED', 'Sign in before changing your password.', 401);
    }
    try {
      await this.coordinator.exclusive(async () => {
        this.assertGeneration(generation);
        await this.request<Record<string, never>>('POST', '/change-password', { currentPassword, newPassword }, bearer);
        this.assertGeneration(generation);
        this.invalidate();
        this.cleanupRequired = false;
        this.stateValue.set('anonymous');
        this.noticeValue.set('Password changed. Sign in again with your new password.');
        this.coordinator.broadcast({ type: 'signed-out', cleanupRequired: false });
      });
    } catch (error) {
      let problem = this.problem(error, 'password');
      if (generation === this.generation && problem.status === 401 && problem.code !== 'INVALID_CREDENTIALS') {
        this.rejectAccessToken(bearer);
        if (mustChangePassword) {
          try {
            await this.logout();
            this.noticeValue.set('Sign in with your current password, then choose a new password.');
          } catch {
            // logout already published an explicit, recoverable unconfirmed state.
          }
        }
      } else if (generation === this.generation && problem.status === 0
        && !['SESSION_CHANGED', 'AUTH_BUSY', 'BROWSER_UNSUPPORTED'].includes(problem.code)) {
        this.invalidate();
        this.cleanupRequired = true;
        this.stateValue.set('unavailable');
        problem = new AuthProblem('SESSION_UNCONFIRMED',
          'Password change could not be confirmed. Sign out to clear this session before signing in again.');
        this.noticeValue.set(problem.message);
        this.coordinator.broadcast({ type: 'signed-out', cleanupRequired: true });
      }
      // A wrong current password or a policy failure does not end the valid session.
      throw problem;
    }
  }

  isApiRequest(url: string): boolean {
    try {
      const resolved = new URL(url, this.browser.origin);
      return resolved.origin === this.browser.origin && !resolved.username && !resolved.password
        && resolved.pathname.startsWith('/api/v1/');
    } catch {
      return false;
    }
  }

  isPublicAuthRequest(url: string): boolean {
    try { return this.isApiRequest(url) && PUBLIC_AUTH_PATHS.has(new URL(url, this.browser.origin).pathname); }
    catch { return false; }
  }

  accessTokenFor(url: string): string | null {
    if (!this.isApiRequest(url) || this.isPublicAuthRequest(url)) return null;
    // Guest catalog reads must not attach the staff bearer credential.
    try {
      const path = new URL(url, this.browser.origin).pathname;
      if (path === '/api/v1/storefront/categories' || path === '/api/v1/storefront/products'
        || (path.startsWith('/api/v1/storefront/products/') && /^[a-z0-9]+(-[a-z0-9]+)*$/.test(path.substring('/api/v1/storefront/products/'.length)))) return null;
    } catch { return null; }
    return this.access;
  }

  requestGeneration(): number { return this.generation; }

  checkRequestGeneration(expected: number): void { this.assertGeneration(expected); }

  /** One refresh per tab; a late 401 for the predecessor reuses the already renewed token. */
  async recoverAfterUnauthorized(previousToken: string, expectedGeneration: number): Promise<void> {
    this.assertGeneration(expectedGeneration);
    if (this.access && this.access !== previousToken) return;
    if (!this.access || this.state() !== 'authenticated') {
      throw new AuthProblem('UNAUTHENTICATED', 'Your session has ended. Sign in again.', 401);
    }
    await this.refreshSession(false);
    this.assertGeneration(expectedGeneration);
  }

  rejectAccessToken(token: string): void {
    if (this.access !== token) return;
    this.invalidate();
    this.stateValue.set('anonymous');
    this.noticeValue.set('Your session has ended. Sign in again.');
  }

  toProblem(error: unknown): AuthProblem {
    return this.problem(error);
  }

  private async restore(): Promise<void> {
    this.requireBrowser();
    this.requireCleanSession();
    return this.refreshSession(true);
  }

  private refreshSession(showProgress: boolean): Promise<void> {
    if (this.refreshing) return this.refreshing;
    this.requireBrowser();
    this.requireCleanSession();
    const generation = this.generation;
    if (showProgress) this.stateValue.set('initializing');
    const refresh = this.coordinator.exclusive(async () => {
      this.assertGeneration(generation);
      try {
        const credentials = await this.cookiePost<AccessCredentials>('/refresh', {}, generation);
        this.assertGeneration(generation);
        this.acceptCredentials(credentials);
        await this.loadUser(generation);
        this.noticeValue.set(null);
      } catch (error) {
        const problem = this.problem(error);
        this.assertGeneration(generation);
        if (problem.code === 'PASSWORD_CHANGE_REQUIRED') {
          // The existing cookie would otherwise cause login409. Cleanup is a distinct,
          // deliberate logout operation, not another attempt to rotate that cookie.
          this.clearMemory();
          this.cleanupRequired = true;
          try {
            await this.cookiePost<Record<string, never>>('/logout', {}, generation);
            this.assertGeneration(generation);
            this.clearMemory();
            this.cleanupRequired = false;
            this.noticeValue.set('Sign in with your current password, then choose a new password.');
            this.coordinator.broadcast({ type: 'signed-out', cleanupRequired: false });
          } catch {
            this.assertGeneration(generation);
            this.noticeValue.set(SIGNED_OUT_UNCONFIRMED);
            this.coordinator.broadcast({ type: 'signed-out', cleanupRequired: true });
          }
          this.stateValue.set('anonymous');
        } else if (problem.status === 0 && problem.code !== 'SESSION_CHANGED' && problem.code !== 'AUTH_BUSY') {
          this.clearMemory();
          this.cleanupRequired = true;
          this.stateValue.set('unavailable');
          this.noticeValue.set(UNCONFIRMED);
          this.coordinator.broadcast({ type: 'signed-out', cleanupRequired: true });
          throw new AuthProblem('SESSION_UNCONFIRMED', UNCONFIRMED);
        } else if (problem.status === 503) {
          // Availability is not proof of logout and must never trigger another refresh.
          this.clearMemory();
          this.stateValue.set('unavailable');
          this.noticeValue.set(problem.message);
        } else {
          this.clearMemory();
          this.stateValue.set('anonymous');
          this.noticeValue.set(problem.status === 401 ? null : problem.message);
        }
        throw problem;
      }
    }).catch((error: unknown) => {
      const problem = this.problem(error);
      if (generation === this.generation && this.state() === 'initializing') {
        this.clearMemory();
        this.stateValue.set(problem.status === 503 ? 'unavailable' : 'anonymous');
        this.noticeValue.set(problem.message);
      }
      throw problem;
    });
    this.refreshing = refresh.finally(() => {
      if (this.refreshing === tracked) this.refreshing = undefined;
    });
    const tracked = this.refreshing;
    return tracked;
  }

  private async cookiePost<T>(path: string, body: unknown, generation: number): Promise<T> {
    this.assertGeneration(generation);
    const csrf = this.csrf ?? await this.bootstrapCsrf(generation);
    this.assertGeneration(generation);
    try {
      return await this.request<T>('POST', path, body, undefined, csrf.token);
    } catch (error) {
      const problem = this.problem(error);
      if (problem.status !== 403 || problem.code !== 'CSRF_INVALID') throw error;
      // The server guarantees CSRF rejection happens before auth side effects.
      this.assertGeneration(generation);
      this.csrf = null;
      const fresh = await this.bootstrapCsrf(generation);
      this.assertGeneration(generation);
      return this.request<T>('POST', path, body, undefined, fresh.token);
    }
  }

  private async bootstrapCsrf(generation: number): Promise<CsrfValue> {
    const value = await this.request<CsrfValue>('GET', '/csrf');
    this.assertGeneration(generation);
    if (!value || value.headerName !== 'X-CSRF-Token' || typeof value.token !== 'string'
      || value.token.length < 8 || value.token.length > 4096) {
      throw new AuthProblem('INVALID_RESPONSE', 'The server returned an unexpected sign-in response. Please contact your administrator.');
    }
    this.csrf = { token: value.token, headerName: 'X-CSRF-Token' };
    return this.csrf;
  }

  private acceptCredentials(value: AccessCredentials): void {
    if (!value || typeof value.accessToken !== 'string' || !value.accessToken || value.accessToken.length > 4096
      || value.tokenType !== 'Bearer' || !Number.isInteger(value.expiresIn) || value.expiresIn < 1 || value.expiresIn > 900
      || typeof value.expiresAt !== 'string' || !Number.isFinite(Date.parse(value.expiresAt))) {
      throw new AuthProblem('INVALID_RESPONSE', 'The server returned an unexpected sign-in response. Please contact your administrator.');
    }
    this.access = value.accessToken;
  }

  private async loadUser(generation: number): Promise<void> {
    const user = await this.request<AuthUser>('GET', '/me', undefined, this.access ?? undefined);
    this.assertGeneration(generation);
    if (!user || !Number.isSafeInteger(user.id) || user.id < 1 || !Number.isSafeInteger(user.shopId) || user.shopId < 1
      || typeof user.username !== 'string' || !user.username || typeof user.displayName !== 'string'
      || !['ADMIN', 'MANAGER', 'CASHIER'].includes(user.role) || typeof user.mustChangePassword !== 'boolean'
      || !Array.isArray(user.permissions) || user.permissions.some((permission) => typeof permission !== 'string')) {
      throw new AuthProblem('INVALID_RESPONSE', 'The server returned an unexpected account response. Please contact your administrator.');
    }
    this.userValue.set(Object.freeze({ ...user, permissions: Object.freeze([...user.permissions]) }));
    this.stateValue.set('authenticated');
  }

  private async request<T>(method: 'GET' | 'POST', path: string, body?: unknown, bearer?: string, csrf?: string): Promise<T> {
    let headers = new HttpHeaders({ 'Cache-Control': 'no-store', Pragma: 'no-cache' });
    if (bearer) headers = headers.set('Authorization', `Bearer ${bearer}`);
    if (csrf) headers = headers.set('X-CSRF-Token', csrf);
    const response = await firstValueFrom(this.http.request<ApiEnvelope<T>>(method, AUTH_PATH + path, {
      body, headers, withCredentials: true, cache: 'no-store',
    }).pipe(timeout({ first: 15_000 })));
    if (!response || response.success !== true || !('data' in response)) {
      throw new AuthProblem('INVALID_RESPONSE', 'The server returned an unexpected response. Please contact your administrator.');
    }
    return response.data;
  }

  private requireBrowser(): void {
    if (this.coordinator.supported) return;
    const problem = new AuthProblem('BROWSER_UNSUPPORTED',
      'Open ElectroMart in an up-to-date browser on localhost or HTTPS. This browser cannot safely coordinate sign-in across tabs.');
    this.invalidate();
    this.stateValue.set('blocked');
    this.noticeValue.set(problem.message);
    throw problem;
  }

  private requireCleanSession(): void {
    if (this.cleanupRequired) throw new AuthProblem('SESSION_UNCONFIRMED', UNCONFIRMED);
  }

  private assertGeneration(expected: number): void {
    if (expected !== this.generation) {
      throw new AuthProblem('SESSION_CHANGED', 'The session changed in another action or tab. Please sign in again.');
    }
  }

  private clearMemory(): void {
    this.access = null;
    this.csrf = null;
    this.userValue.set(null);
  }

  private invalidate(): void {
    this.generation += 1;
    this.clearMemory();
  }

  private problem(error: unknown, operation?: 'login' | 'password'): AuthProblem {
    if (error instanceof AuthProblem) return error;
    if (error instanceof TimeoutError) return new AuthProblem('CONNECTION_UNCONFIRMED', 'The request timed out and its result could not be confirmed. Check your connection.');
    if (!(error instanceof HttpErrorResponse)) {
      return new AuthProblem('REQUEST_FAILED', 'The request could not be completed. Please try again.');
    }
    const code = typeof error.error?.code === 'string' ? error.error.code as string : 'REQUEST_FAILED';
    const messages: Record<string, string> = {
      INVALID_CREDENTIALS: operation === 'password' ? 'The current password is incorrect.' : 'The username or password is incorrect, or this account is unavailable.',
      UNAUTHENTICATED: 'Your session has ended. Sign in again.',
      AUTH_SESSION_EXISTS: 'A session is already open in this browser. Continue that session or sign out before switching accounts.',
      PASSWORD_CHANGE_REQUIRED: 'Sign in with your current password, then choose a new password.',
      PASSWORD_POLICY: 'Choose an uncommon password with at least 12 characters and no more than 72 UTF-8 bytes.',
      VALIDATION_ERROR: 'Check the entered details and try again.',
      CSRF_INVALID: 'The sign-in page expired. Please try again.',
      ORIGIN_INVALID: 'The app and server addresses do not match. Ask your administrator to check the local setup.',
      RATE_LIMITED: 'Too many attempts. Wait a moment before trying again.',
      AUTH_STORE_UNAVAILABLE: 'The server is temporarily unavailable. Please try again when the connection is restored.',
    };
    const fallback = error.status === 0 ? 'The request could not be confirmed. Check your connection.'
      : error.status === 401 ? 'Your session has ended. Sign in again.'
      : error.status === 403 ? 'You do not have permission to perform this action.'
      : error.status === 429 ? 'Too many attempts. Wait a moment before trying again.'
      : error.status >= 500 ? 'The server is temporarily unavailable. Please try again when the connection is restored.'
      : 'The request could not be completed. Check the entered details and try again.';
    // Never reflect arbitrary API messages, request URLs, stack traces or bodies.
    return new AuthProblem(Object.hasOwn(messages, code) ? code : 'REQUEST_FAILED', messages[code] ?? fallback, error.status);
  }
}
