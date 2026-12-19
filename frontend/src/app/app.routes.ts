import type { Routes } from '@angular/router';

import { authGuard } from './core/guards/auth.guard';

import { roleGuard } from './core/guards/role.guard';

import { ALL_ROLES, NAVIGATION_ITEMS } from './core/constants/navigation.constants';

const businessRoutes: Routes = NAVIGATION_ITEMS.filter(
  (i) =>
    !['dashboard', 'credit', 'returns', 'expenses', 'reports', 'notifications'].includes(i.path),
)

  .map((i) => ({
    path: i.path,

    title: i.label + ' | ElectroMart',

    data: {
      title: i.label,
      description: i.description,
      roles: i.roles,
    },

    loadComponent: () => {
      switch (i.path) {
        case 'settings':
          return import('./features/shop/settings/settings').then((m) => m.Settings);

        case 'employees':
          return import('./features/employee/employees/employees').then((m) => m.Employees);

        case 'categories':
          return import('./features/category/categories/categories').then((m) => m.Categories);

        case 'brands':
          return import('./features/brand/brands/brands').then((m) => m.Brands);

        case 'products':
          return import('./features/product/products/products').then((m) => m.Products);

        case 'suppliers':
          return import('./features/supplier/suppliers/suppliers').then((m) => m.Suppliers);

        case 'purchases':
          return import('./features/purchase/purchases/purchases').then((m) => m.Purchases);

        case 'inventory':
          return import('./features/inventory/inventory/inventory').then((m) => m.Inventory);

        case 'customers':
          return import('./features/customer/customers/customers').then((m) => m.Customers);

        case 'billing':
          return import('./features/billing/billing').then((m) => m.Billing);

        case 'sales':
          return import('./features/sales/sales-page').then((m) => m.SalesPage);

        case 'payments':
          return import('./features/payment/payments').then((m) => m.Payments);

        default:
          return import('./shared/components/coming-soon/coming-soon').then((m) => m.ComingSoon);
      }
    },
  }));

const managers = ['SHOP_ADMIN', 'MANAGER'];

const finance = [...managers, 'ACCOUNTANT'];

export const routes: Routes = [
  {
    path: '',
    redirectTo: 'login',
    pathMatch: 'full',
  },

  {
    path: 'login',

    title: 'Login | ElectroMart',

    loadComponent: () => import('./features/auth/login/login').then((m) => m.Login),
  },

  {
    path: 'register',

    title: 'Register | ElectroMart',

    loadComponent: () => import('./features/auth/register/register').then((m) => m.Register),
  },

  {
    path: '',

    canActivate: [authGuard],

    canActivateChild: [authGuard, roleGuard],

    loadComponent: () => import('./layouts/admin-layout/admin-layout').then((m) => m.AdminLayout),

    children: [
      {
        path: 'dashboard',

        title: 'Dashboard | ElectroMart',

        data: {
          roles: ALL_ROLES,
        },

        loadComponent: () =>
          import('./features/notification/dashboard-page').then((m) => m.DashboardPage),
      },

      {
        path: 'notifications',

        title: 'Notifications | ElectroMart',

        data: {
          title: 'Notifications',
          roles: finance,
        },

        loadComponent: () =>
          import('./features/notification/notifications').then((m) => m.Notifications),
      },

      {
        path: 'credit',

        title: 'Udhaar Khata | ElectroMart',

        data: {
          title: 'Udhaar Khata',
          roles: finance,
        },

        loadComponent: () =>
          import('./features/credit/pages/ledger/ledger').then((m) => m.CreditLedger),
      },

      {
        path: 'returns',

        title: 'Sales returns | ElectroMart',

        data: {
          title: 'Sales returns',
          roles: managers,
        },

        loadComponent: () =>
          import('./features/sales-return/pages/returns/returns').then((m) => m.Returns),
      },

      {
        path: 'expenses',

        title: 'Expenses | ElectroMart',

        data: {
          title: 'Expenses',
          roles: finance,
        },

        loadComponent: () =>
          import('./features/expense/pages/expenses/expenses').then((m) => m.Expenses),
      },

      {
        path: 'reports',

        title: 'Reports | ElectroMart',

        data: {
          title: 'Reports',
          roles: finance,
        },

        loadComponent: () =>
          import('./features/report/pages/reports/reports').then((m) => m.Reports),
      },

      ...businessRoutes,
    ],
  },

  {
    path: '**',
    redirectTo: 'login',
  },
];
