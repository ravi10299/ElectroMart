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

const cataloguePermission: CanActivateFn = async (route) => {
  const auth = inject(AuthService);
  const router = inject(Router);
  await auth.initialize();
  const user = auth.user();
  if (!user) return router.parseUrl('/login');
  if (user.mustChangePassword) return router.parseUrl('/account/password');
  const permission = route.data['permission'] as string;
  return user.permissions.includes(permission) ? true : router.parseUrl('/account');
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
  {
    path: 'suppliers',
    title: 'Suppliers · ElectroMart',
    canActivate: [cataloguePermission],
    data: { permission: 'suppliers:read' },
    loadComponent: () => import('./features/suppliers/suppliers.component').then(m => m.SuppliersComponent),
  },
  {
    path: 'purchases/receipts',
    title: 'Receive goods · ElectroMart',
    canActivate: [cataloguePermission],
    data: { permission: 'purchases:read' },
    loadComponent: () => import('./features/purchases/goods-receiving.component').then(m => m.GoodsReceivingComponent),
  },
  {
    path: 'inventory',
    title: 'Inventory · ElectroMart',
    canActivate: [cataloguePermission],
    data: { permission: 'inventory:read' },
    loadComponent: () => import('./features/inventory/inventory.component').then((m) => m.InventoryComponent),
  },
  {
    path: 'catalog/products/:id/trade',
    title: 'Prices & barcodes · ElectroMart',
    canActivate: [cataloguePermission],
    data: { permission: 'products:read' },
    loadComponent: () => import('./features/trade/product-trade.component').then((m) => m.ProductTradeComponent),
  },
  {
    path: 'catalog/barcode-lookup',
    title: 'Barcode lookup · ElectroMart',
    canActivate: [cataloguePermission],
    data: { permission: 'products:read' },
    loadComponent: () => import('./features/trade/barcode-lookup.component').then((m) => m.BarcodeLookupComponent),
  },
  {
    path: 'catalog/products',
    title: 'Products · ElectroMart',
    canActivate: [cataloguePermission],
    data: { permission: 'products:read' },
    loadComponent: () => import('./features/catalog/products.component').then((m) => m.ProductsComponent),
  },
  ...(['categories', 'brands', 'units', 'tax-rates'] as const).map((kind) => ({
    path: `catalog/${kind}`,
    title: `${kind === 'tax-rates' ? 'Tax rates' : kind.charAt(0).toUpperCase() + kind.slice(1)} · ElectroMart`,
    canActivate: [cataloguePermission],
    data: { kind, permission: `${kind}:read` },
    loadComponent: () => import('./features/catalog/masters.component').then((m) => m.MastersComponent),
  })),
  { path: 'catalog', pathMatch: 'full', redirectTo: 'catalog/products' },
  { path: '', pathMatch: 'full', redirectTo: 'account' },
  { path: '**', redirectTo: 'account' },
];
