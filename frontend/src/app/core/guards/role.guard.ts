import { inject } from '@angular/core';

import { CanActivateChildFn, Router } from '@angular/router';

import { AuthService } from '../services/auth.service';

import { Role } from '../../features/auth/models/auth.model';

export const roleGuard: CanActivateChildFn = (route) => {
  const authService = inject(AuthService);

  const router = inject(Router);

  if (!authService.isAuthenticated()) {
    return router.createUrlTree(['/login']);
  }

  const user = authService.user();

  if (!user) {
    return router.createUrlTree(['/login']);
  }

  const allowedRoles = route.data['roles'] as readonly Role[] | undefined;

  if (!allowedRoles || allowedRoles.includes(user.role)) {
    return true;
  }

  return router.createUrlTree(['/dashboard']);
};
