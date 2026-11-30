import { inject } from '@angular/core';
import { CanActivateFn, Router, Routes } from '@angular/router';
import { AuthService, authGuard, passwordGuard } from './core/auth';

const signedOutGuard: CanActivateFn = async () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  await auth.initialize();
  return auth.user()
    ? router.parseUrl(auth.user()!.mustChangePassword ? '/account/password' : '/account')
    : true;
};

export const routes: Routes = [
  {
    path: 'login',
    title: 'Sign in · ElectroMart',
    canActivate: [signedOutGuard],
    loadComponent: () => import('./features/auth/login.component').then((m) => m.LoginComponent),
  },
  {
    path: 'account/password',
    title: 'Change password · ElectroMart',
    canActivate: [passwordGuard],
    loadComponent: () => import('./features/auth/change-password.component').then((m) => m.ChangePasswordComponent),
  },
  {
    path: 'account',
    title: 'Your workspace · ElectroMart',
    canActivate: [authGuard],
    loadComponent: () => import('./features/account/account.component').then((m) => m.AccountComponent),
  },
  { path: '', pathMatch: 'full', redirectTo: 'account' },
  { path: '**', redirectTo: 'account' },
];
