import { Injectable, inject, signal } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Router } from '@angular/router';
import { firstValueFrom, from, map, Observable, switchMap, tap } from 'rxjs';
import { API_BASE_URL, AUTH_API } from '../constants/api.constants';
import type { ApiResponse } from '../../shared/models/api-response.model';
import type {
  CurrentUserResponse,
  LoginRequest,
  LoginResponse,
  RegisterRequest,
  RegisterResponse,
} from '../../features/auth/models/auth.model';

interface RestoredSession {
  accessToken: string;
  expiresAt: number;
}

export const BROWSER_SESSION_URL = API_BASE_URL + '/browser-session';
const TAB_KEY = 'electromart.browser.tab.v1';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly currentUser = signal<CurrentUserResponse | null>(null);
  readonly user = this.currentUser.asReadonly();

  private readonly accessToken = signal<string | null>(null);
  private expiresAt = 0;
  private timer?: ReturnType<typeof setTimeout>;
  private pending?: Promise<boolean>;
  private generation = 0;

  register(request: RegisterRequest): Observable<RegisterResponse> {
    return this.http
      .post<ApiResponse<RegisterResponse>>(AUTH_API.REGISTER, request)
      .pipe(map((r) => this.unwrap(r)));
  }

  login(request: LoginRequest): Observable<LoginResponse> {
    const version = ++this.generation;
    return this.http.post<ApiResponse<LoginResponse>>(AUTH_API.LOGIN, request).pipe(
      map((r) => this.unwrap(r)),
      switchMap((data) => from(this.start(data, version))),
    );
  }

  getCurrentUser(): Observable<CurrentUserResponse> {
    const version = this.generation;
    return this.http.get<ApiResponse<CurrentUserResponse>>(AUTH_API.ME).pipe(
      map((r) => this.unwrap(r)),
      tap((user) => {
        if (version === this.generation && this.getAccessToken()) this.currentUser.set(user);
      }),
    );
  }

  getAccessToken(): string | null {
    const token = this.accessToken();
    return Date.now() < this.expiresAt ? token : null;
  }

  isAuthenticated(): boolean {
    return !!this.getAccessToken() && !!this.user();
  }

  async ensureSession(): Promise<boolean> {
    if (this.isAuthenticated()) return true;
    if (this.pending) return this.pending;
    const tab = this.readTab();
    if (!tab) return false;

    const task = this.restore(tab, this.generation);
    this.pending = task;
    try {
      return await task;
    } finally {
      if (this.pending === task) this.pending = undefined;
    }
  }

  logout(): void {
    this.clear();
    void this.router.navigateByUrl('/login', { replaceUrl: true });
  }

  private async start(data: LoginResponse, version: number): Promise<LoginResponse> {
    const expiresAt = Date.now() + Number(data.expiresIn) * 1000;
    if (!data.accessToken || !data.user || !Number.isFinite(expiresAt) || expiresAt <= Date.now()) {
      throw new Error('Invalid login response');
    }
    if (version !== this.generation) throw new Error('Login cancelled');
    const oldTab = this.readTab();
    const tab = crypto.randomUUID();
    await firstValueFrom(
      this.http.post<void>(BROWSER_SESSION_URL, null, {
        ...this.options(tab),
        headers: { 'X-ElectroMart-Tab': tab, Authorization: 'Bearer ' + data.accessToken },
      }),
    );

    if (version !== this.generation || Date.now() >= expiresAt) {
      this.forget(tab);
      throw new Error('Login cancelled or expired');
    }
    try {
      // Only a tab label. The JWT stays in memory and the server's HttpOnly cookie.
      sessionStorage.setItem(TAB_KEY, tab);
    } catch {
      this.forget(tab);
      throw new Error('Allow site storage for ElectroMart and try again.');
    }
    if (oldTab && oldTab !== tab) this.forget(oldTab);
    this.setSession(data.accessToken, expiresAt, data.user);
    return data;
  }

  private async restore(tab: string, version: number): Promise<boolean> {
    try {
      const saved = await firstValueFrom(
        this.http.get<RestoredSession>(BROWSER_SESSION_URL, this.options(tab)),
      );
      if (this.generation !== version) return false;
      if (
        !saved?.accessToken ||
        !Number.isFinite(saved.expiresAt) ||
        saved.expiresAt <= Date.now()
      ) {
        this.clear();
        return false;
      }
      // Ask Spring for the current role and shop before activating any protected view.
      const result = await firstValueFrom(
        this.http.get<ApiResponse<CurrentUserResponse>>(AUTH_API.ME, {
          headers: { Authorization: 'Bearer ' + saved.accessToken },
          timeout: 12000,
        }),
      );
      if (this.generation !== version) return false;
      const user = this.unwrap(result);
      if (!user?.role || saved.expiresAt <= Date.now()) {
        this.clear();
        return false;
      }
      this.setSession(saved.accessToken, saved.expiresAt, user);
      return true;
    } catch (error) {
      if (version !== this.generation) return false;
      if (error instanceof HttpErrorResponse && [401, 403].includes(error.status)) {
        this.clear();
        return false;
      }
      throw error;
    }
  }

  private setSession(token: string, expiresAt: number, user: CurrentUserResponse): void {
    clearTimeout(this.timer);
    this.accessToken.set(token);
    this.expiresAt = expiresAt;
    this.currentUser.set(user);
    const check = () => {
      const ms = this.expiresAt - Date.now();
      if (ms <= 0) this.logout();
      else this.timer = setTimeout(check, Math.min(ms, 2147483647));
    };
    check();
  }

  private clear(): void {
    const tab = this.readTab();
    ++this.generation;
    clearTimeout(this.timer);
    this.pending = undefined;
    this.accessToken.set(null);
    this.expiresAt = 0;
    this.currentUser.set(null);
    try {
      sessionStorage.removeItem(TAB_KEY);
    } catch {
      /* Storage unavailable. */
    }
    if (tab) this.forget(tab);
  }

  private readTab(): string | null {
    try {
      return sessionStorage.getItem(TAB_KEY);
    } catch {
      return null;
    }
  }

  private options(tab: string) {
    return { withCredentials: true, headers: { 'X-ElectroMart-Tab': tab }, timeout: 12000 };
  }

  private forget(tab: string): void {
    this.http.delete<void>(BROWSER_SESSION_URL, this.options(tab)).subscribe({
      error: () => {
        /* The local tab has been cleared. The original JWT still expires. */
      },
    });
  }

  private unwrap<T>(response: ApiResponse<T>): T {
    if (!response.success || response.data == null) {
      throw new Error(response.message || 'Request failed');
    }
    return response.data;
  }
}
