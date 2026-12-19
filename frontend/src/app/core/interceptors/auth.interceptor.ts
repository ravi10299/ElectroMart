import { inject } from '@angular/core';
import { HttpErrorResponse, type HttpInterceptorFn } from '@angular/common/http';
import { catchError, throwError } from 'rxjs';
import { API_BASE_URL, AUTH_API } from '../constants/api.constants';
import { AuthService, BROWSER_SESSION_URL } from '../services/auth.service';

export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const path = req.url.split('?')[0];
  if (
    !path.startsWith(API_BASE_URL + '/') ||
    path === AUTH_API.LOGIN ||
    path === AUTH_API.REGISTER ||
    path === BROWSER_SESSION_URL ||
    req.headers.has('Authorization')
  ) {
    return next(req);
  }

  const auth = inject(AuthService);
  const token = auth.getAccessToken();
  if (!token) return next(req);

  const signed = req.clone({ setHeaders: { Authorization: 'Bearer ' + token } });
  return next(signed).pipe(
    catchError((error: unknown) => {
      // A delayed 401 from an earlier login must not clear the current session.
      if (
        error instanceof HttpErrorResponse &&
        error.status === 401 &&
        auth.getAccessToken() === token
      ) {
        auth.logout();
      }
      return throwError(() => error);
    }),
  );
};
