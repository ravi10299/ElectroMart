import { DestroyRef, Injectable, InjectionToken, inject } from '@angular/core';
import { AuthProblem } from './auth.models';

export type AuthEvent =
  | { readonly type: 'signed-out'; readonly cleanupRequired: boolean }
  | { readonly type: 'account-changed' };

export interface AuthBrowser {
  readonly origin: string;
  readonly secureContext: boolean;
  readonly locks: LockManager | undefined;
  readonly createChannel: (() => BroadcastChannel) | undefined;
}

export const AUTH_BROWSER = new InjectionToken<AuthBrowser>('ElectroMart auth browser', {
  providedIn: 'root',
  factory: () => ({
    origin: typeof location === 'undefined' ? '' : location.origin,
    secureContext: typeof isSecureContext !== 'undefined' && isSecureContext,
    locks: typeof navigator === 'undefined' ? undefined : navigator.locks,
    createChannel: typeof BroadcastChannel === 'undefined'
      ? undefined
      : () => new BroadcastChannel('electromart-auth-events-v1'),
  }),
});

/** Serializes cookie mutations across tabs. Events never contain tokens or identities. */
@Injectable({ providedIn: 'root' })
export class AuthCoordinator {
  private readonly browser = inject(AUTH_BROWSER);
  private readonly destroyRef = inject(DestroyRef);
  private readonly listeners = new Set<(event: AuthEvent) => void>();
  private channel: BroadcastChannel | undefined;

  constructor() {
    if (this.browser.secureContext && this.browser.locks && this.browser.createChannel) {
      try {
        this.channel = this.browser.createChannel();
        this.channel.onmessage = ({ data }: MessageEvent<unknown>) => {
          if (!data || typeof data !== 'object') return;
          const event = data as Record<string, unknown>;
          if (event['type'] === 'account-changed') {
            this.listeners.forEach((listener) => listener({ type: 'account-changed' }));
          } else if (event['type'] === 'signed-out' && typeof event['cleanupRequired'] === 'boolean') {
            this.listeners.forEach((listener) => listener({
              type: 'signed-out', cleanupRequired: event['cleanupRequired'] as boolean,
            }));
          }
        };
      } catch {
        this.channel = undefined;
      }
    }
    this.destroyRef.onDestroy(() => {
      this.channel?.close();
      this.listeners.clear();
    });
  }

  get supported(): boolean {
    return this.channel !== undefined && this.browser.locks !== undefined;
  }

  subscribe(listener: (event: AuthEvent) => void): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  broadcast(event: AuthEvent): void {
    this.channel?.postMessage(event);
  }

  async exclusive<T>(work: () => Promise<T>): Promise<T> {
    if (!this.supported || !this.browser.locks) {
      throw new AuthProblem('BROWSER_UNSUPPORTED',
        'Open ElectroMart in an up-to-date browser on localhost or HTTPS. This browser cannot safely coordinate sign-in across tabs.');
    }
    const waiting = new AbortController();
    const timer = setTimeout(() => waiting.abort(), 30_000);
    try {
      return await this.browser.locks.request('electromart-auth-cookie-v1',
        { mode: 'exclusive', signal: waiting.signal }, async () => {
          clearTimeout(timer);
          return work();
        });
    } catch (error) {
      if (error instanceof DOMException && error.name === 'AbortError') {
        throw new AuthProblem('AUTH_BUSY', 'Another ElectroMart tab is finishing sign-in. Wait a moment, then try again.');
      }
      throw error;
    } finally {
      clearTimeout(timer);
    }
  }
}
