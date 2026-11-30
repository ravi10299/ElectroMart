import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';

export const authGuard: CanActivateFn = async () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  await auth.initialize();
  const user = auth.user();
  if (auth.state() !== 'authenticated' || !user) return router.createUrlTree(['/login']);
  return user.mustChangePassword ? router.createUrlTree(['/account/password']) : true;
};

export const passwordGuard: CanActivateFn = async () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  await auth.initialize();
  return auth.state() === 'authenticated' && auth.user() ? true : router.createUrlTree(['/login']);
};
