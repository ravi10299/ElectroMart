import { HttpErrorResponse, HttpEvent, HttpEventType, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, from, switchMap, tap, throwError } from 'rxjs';
import { AuthService } from './auth.service';

export const authInterceptor: HttpInterceptorFn = (request, next) => {
  const auth = inject(AuthService);
  if (!auth.isApiRequest(request.url)) return next(request);
  const generation = auth.requestGeneration();
  const token = auth.accessTokenFor(request.url);
  const outgoing = request.clone({
    setHeaders: { 'Cache-Control': 'no-store', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    cache: 'no-store',
  });
  if (auth.isPublicAuthRequest(request.url)) return next(outgoing);

  // Old account responses must not populate a newly signed-in account's view.
  const checkResponse = tap<HttpEvent<unknown>>((event) => {
    if (event.type === HttpEventType.Response) auth.checkRequestGeneration(generation);
  });
  return next(outgoing).pipe(checkResponse, catchError((error: unknown) => {
    auth.checkRequestGeneration(generation);
    if (!(error instanceof HttpErrorResponse) || error.status !== 401 || !token) return throwError(() => error);
    // Never replay a write. A timeout or rejected financial operation needs its own
    // explicit workflow and idempotency contract, not a generic auth interceptor.
    if (request.method !== 'GET' && request.method !== 'HEAD') {
      auth.rejectAccessToken(token);
      return throwError(() => error);
    }
    return from(auth.recoverAfterUnauthorized(token, generation)).pipe(switchMap(() => {
      auth.checkRequestGeneration(generation);
      const renewed = auth.accessTokenFor(request.url);
      if (!renewed) return throwError(() => error);
      return next(outgoing.clone({ setHeaders: { Authorization: `Bearer ${renewed}` } })).pipe(checkResponse,
        catchError((retryError: unknown) => {
          auth.checkRequestGeneration(generation);
          if (retryError instanceof HttpErrorResponse && retryError.status === 401) auth.rejectAccessToken(renewed);
          return throwError(() => retryError);
        }),
      );
    }));
  }));
};
