import { inject } from '@angular/core';
import type { CanActivateFn } from '@angular/router';
import { Router } from '@angular/router';
import { AuthService } from '../services/auth.service';

export const authGuard: CanActivateFn = async () => {
  const auth = inject(AuthService);
  const router = inject(Router);

  for (;;) {
    try {
      return (await auth.ensureSession()) ? true : router.createUrlTree(['/login']);
    } catch {
      // Do not destroy a valid session during an outage.
      if (
        typeof window === 'undefined' ||
        !window.confirm(
          'Could not verify your session. Check the backend and connection. ' +
            'Press OK to retry or Cancel to open Login.',
        )
      ) {
        return router.createUrlTree(['/login']);
      }
    }
  }
};
