export type AuthState = 'initializing' | 'anonymous' | 'authenticated' | 'unavailable' | 'blocked';

export interface AuthUser {
  readonly id: number;
  readonly username: string;
  readonly displayName: string;
  readonly role: 'ADMIN' | 'MANAGER' | 'CASHIER';
  readonly permissions: readonly string[];
  readonly shopId: number;
  readonly mustChangePassword: boolean;
}

export interface ApiEnvelope<T> {
  readonly success: true;
  readonly data: T;
  readonly message: string;
  readonly timestamp: string;
}

export interface AccessCredentials {
  readonly accessToken: string;
  readonly tokenType: 'Bearer';
  readonly expiresIn: number;
  readonly expiresAt: string;
}

export interface CsrfValue {
  readonly token: string;
  readonly headerName: 'X-CSRF-Token';
}

/** Deliberately contains no HTTP request, response body or credential. */
export class AuthProblem extends Error {
  constructor(
    readonly code: string,
    message: string,
    readonly status = 0,
  ) {
    super(message);
    this.name = 'AuthProblem';
  }
}
