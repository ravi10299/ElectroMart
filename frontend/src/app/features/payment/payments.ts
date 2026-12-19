import { Component, computed, signal } from '@angular/core';
import { NgComponentOutlet } from '@angular/common';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/services/auth.service';
import { NAVIGATION_ITEMS } from '../../core/constants/navigation.constants';
import { CreditLedger } from '../credit/pages/ledger/ledger';
import { Sales } from '../sales/sales';

import type { SupplierPayments } from './supplier/supplier-payments';

@Component({
  selector: 'app-payments',
  standalone: true,
  imports: [NgComponentOutlet, RouterLink],
  template: `
    <header>
      <h1>Payments</h1>
      @if (can('billing')) {
        <a routerLink="/billing">+ New POS bill</a>
      }
    </header>

    <nav aria-label="Payment views">
      @if (canCollect()) {
        <button
          type="button"
          [attr.aria-pressed]="active() === 'customer'"
          (click)="view.set('customer')"
        >
          Customer payments
        </button>
      }
      @if (canSupplier()) {
        <button
          type="button"
          [attr.aria-pressed]="active() === 'supplier'"
          (click)="openSupplier()"
        >
          Supplier payments
        </button>
      }
      @if (can('sales')) {
        <button
          type="button"
          [attr.aria-pressed]="active() === 'sales'"
          (click)="view.set('sales')"
        >
          POS bills
        </button>
      }
    </nav>

    @if (canCollect()) {
      <section [hidden]="active() !== 'customer'">
        <ng-container *ngComponentOutlet="ledgerComponent" />
      </section>
    }

    @if (canSupplier() && supplierComponent()) {
      <section [hidden]="active() !== 'supplier'">
        <ng-container *ngComponentOutlet="supplierComponent()" />
      </section>
    } @else if (active() === 'supplier') {
      @if (loadError()) {
        <p role="alert">
          Supplier ledger failed to load. Check your connection. Save any other work before
          reloading, then open Supplier payments again.
        </p>
        <button type="button" (click)="reloadPage()">Reload payments page</button>
      } @else {
        <p role="status">Loading supplier ledger…</p>
      }
    }
    @if (active() === 'sales') {
      <ng-container *ngComponentOutlet="salesComponent" />
    } @else if (!canCollect()) {
      <p>No payment view is assigned to your role.</p>
    }
  `,
  styles: [
    `
      :host {
        display: block;
        min-width: 0;
        color: #172947;
      }
      header,
      nav {
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        gap: 10px;
      }
      header {
        justify-content: space-between;
      }
      h1 {
        margin: 0;
        font-size: 26px;
      }
      nav {
        margin: 16px 0;
        padding-bottom: 12px;
        border-bottom: 1px solid #dae2ee;
      }
      a,
      button {
        padding: 10px 16px;
        border: 1px solid #d5dfed;
        border-radius: 9px;
        font: inherit;
        font-weight: 600;
        cursor: pointer;
        text-decoration: none;
        background: white;
        color: #254069;
      }
      button[aria-pressed='true'] {
        background: #255dea;
        color: white;
        border-color: #255dea;
      }
      a {
        color: #255dea;
      }
      section[hidden] {
        display: none;
      }
    `,
  ],
})
export class Payments {
  readonly ledgerComponent = CreditLedger;
  readonly salesComponent = Sales;
  readonly view = signal<'customer' | 'supplier' | 'sales'>('customer');
  readonly supplierComponent = signal<typeof SupplierPayments | null>(null);
  readonly loadError = signal(false);
  private loading = false;

  reloadPage() {
    window.location.reload();
  }

  async openSupplier() {
    if (!this.canSupplier()) return;
    this.view.set('supplier');
    if (this.supplierComponent() || this.loading) return;
    this.loading = true;
    this.loadError.set(false);
    try {
      const module = await import('./supplier/supplier-payments');
      this.supplierComponent.set(module.SupplierPayments);
    } catch {
      this.loadError.set(true);
    } finally {
      this.loading = false;
    }
  }

  constructor(private auth: AuthService) {}

  readonly canCollect = computed(() =>
    ['SHOP_ADMIN', 'MANAGER', 'ACCOUNTANT'].includes(this.auth.user()?.role ?? ''),
  );

  can(path: string): boolean {
    return NAVIGATION_ITEMS.some(
      (item) => item.path === path && item.roles.some((role) => role === this.auth.user()?.role),
    );
  }

  readonly canSupplier = computed(() =>
    ['SHOP_ADMIN', 'ACCOUNTANT'].includes(this.auth.user()?.role ?? ''),
  );

  readonly active = computed(() => {
    if (this.view() === 'supplier' && this.canSupplier()) return 'supplier';
    if (this.can('sales') && (!this.canCollect() || this.view() === 'sales')) return 'sales';
    return this.canCollect() ? 'customer' : 'none';
  });
}
