import { Role } from '../../features/auth/models/auth.model';

export interface NavigationItem {
  path: string;
  label: string;
  icon: string;
  description: string;
  roles: readonly Role[];
}

export const ALL_ROLES: readonly Role[] = [
  'SHOP_ADMIN',
  'MANAGER',
  'CASHIER',
  'STAFF',
  'ACCOUNTANT',
];

export const NAVIGATION_ITEMS: readonly NavigationItem[] = [
  {
    path: 'dashboard',
    label: 'Dashboard',
    icon: 'DB',
    description: 'Business overview',
    roles: ALL_ROLES,
  },
  {
    path: 'products',
    label: 'Products',
    icon: 'PR',
    description: 'Manage shop products',
    roles: ['SHOP_ADMIN', 'MANAGER', 'STAFF'],
  },
  {
    path: 'categories',
    label: 'Categories',
    icon: 'CT',
    description: 'Manage product categories',
    roles: ['SHOP_ADMIN', 'MANAGER'],
  },
  {
    path: 'brands',
    label: 'Brands',
    icon: 'BR',
    description: 'Manage product brands',
    roles: ['SHOP_ADMIN', 'MANAGER'],
  },
  {
    path: 'inventory',
    label: 'Inventory',
    icon: 'IN',
    description: 'Manage product stock',
    roles: ['SHOP_ADMIN', 'MANAGER', 'STAFF'],
  },
  {
    path: 'purchases',
    label: 'Purchases',
    icon: 'PU',
    description: 'Manage purchase invoices',
    roles: ['SHOP_ADMIN', 'MANAGER'],
  },
  {
    path: 'suppliers',
    label: 'Suppliers',
    icon: 'SU',
    description: 'Manage suppliers',
    roles: ['SHOP_ADMIN', 'MANAGER'],
  },
  {
    path: 'billing',
    label: 'POS Billing',
    icon: 'POS',
    description: 'Create sales invoices',
    roles: ['SHOP_ADMIN', 'MANAGER', 'CASHIER'],
  },
  {
    path: 'sales',
    label: 'Sales',
    icon: 'SA',
    description: 'Manage sales history',
    roles: ['SHOP_ADMIN', 'MANAGER', 'CASHIER', 'ACCOUNTANT'],
  },
  {
    path: 'customers',
    label: 'Customers',
    icon: 'CU',
    description: 'Manage customer information',
    roles: ['SHOP_ADMIN', 'MANAGER', 'CASHIER'],
  },
  {
    path: 'payments',
    label: 'Payments',
    icon: 'PA',
    description: 'Manage business payments',
    roles: ['SHOP_ADMIN', 'CASHIER', 'ACCOUNTANT'],
  },
  {
    path: 'expenses',
    label: 'Expenses',
    icon: 'EX',
    description: 'Manage shop expenses',
    roles: ['SHOP_ADMIN', 'ACCOUNTANT'],
  },
  {
    path: 'reports',
    label: 'Reports',
    icon: 'RE',
    description: 'Business reports and analytics',
    roles: ['SHOP_ADMIN', 'MANAGER', 'ACCOUNTANT'],
  },
  {
    path: 'employees',
    label: 'Employees',
    icon: 'EM',
    description: 'Manage shop employees',
    roles: ['SHOP_ADMIN'],
  },
  {
    path: 'settings',
    label: 'Settings',
    icon: 'SE',
    description: 'Manage shop settings',
    roles: ['SHOP_ADMIN'],
  },
];
