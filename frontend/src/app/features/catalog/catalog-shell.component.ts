import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { AuthService } from '../../core/auth';
import { BrandComponent } from '../shared/brand.component';

@Component({
  selector: 'em-catalog-shell',
  imports: [RouterLink, RouterLinkActive, MatButtonModule, BrandComponent],
  template: `
    <header class="catalog-header"><div class="header-inner">
      <a routerLink="/account" class="brand" aria-label="ElectroMart account"><em-brand /></a>
      <a mat-stroked-button routerLink="/account">My account</a>
    </div></header>
    <main class="catalog-workspace">
      <nav class="catalog-nav" aria-label="Catalogue sections">
        @for (link of links; track link.path) {
          @if (canRead(link.permission)) {
            <a [routerLink]="link.path" routerLinkActive="selected" ariaCurrentWhenActive="page">{{ link.label }}</a>
          }
        }
      </nav>
      <ng-content />
      <footer>ElectroMart · Shop workspace <span>Shop {{ auth.user()?.shopId }}</span></footer>
    </main>
  `,
  styles: `
    :host{display:block;min-height:100dvh}.catalog-header{background:var(--em-surface);border-bottom:1px solid var(--em-line)}
    .header-inner{max-width:1280px;margin:auto;padding:0 32px;min-height:84px;display:flex;align-items:center;justify-content:space-between;gap:18px}.brand{display:inline-flex;text-decoration:none}
    .catalog-workspace{max-width:1280px;margin:auto;padding:28px 32px 22px}.catalog-nav{display:flex;gap:8px;flex-wrap:wrap;padding-bottom:28px}
    .catalog-nav a{color:var(--em-muted);text-decoration:none;font-size:13px;font-weight:550;padding:10px 15px;border-radius:8px}.catalog-nav a:hover{background:#edf0f5}.catalog-nav a.selected{background:#e8eefb;color:#315dc9}
    footer{display:flex;justify-content:space-between;gap:16px;font-size:11px;color:var(--em-muted);padding-top:28px}
    @media(max-width:700px){.header-inner{min-height:76px;padding:0 20px}.catalog-workspace{padding:22px 20px}.catalog-nav{gap:4px;padding-bottom:22px}.catalog-nav a{padding:9px 10px;font-size:12px}}
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CatalogShellComponent {
  readonly auth = inject(AuthService);
  readonly links = [
    { path: '/catalog/products', label: 'Products', permission: 'products:read' },
    { path: '/inventory', label: 'Inventory', permission: 'inventory:read' },
    { path: '/suppliers', label: 'Suppliers', permission: 'suppliers:read' },
    { path: '/purchases/receipts', label: 'Receive goods', permission: 'purchases:read' },
    { path: '/catalog/barcode-lookup', label: 'Barcode lookup', permission: 'products:read' },
    { path: '/catalog/categories', label: 'Categories', permission: 'categories:read' },
    { path: '/catalog/brands', label: 'Brands', permission: 'brands:read' },
    { path: '/catalog/units', label: 'Units', permission: 'units:read' },
    { path: '/catalog/tax-rates', label: 'Tax rates', permission: 'tax-rates:read' },
  ];
  canRead(permission: string): boolean { return this.auth.user()?.permissions.includes(permission) ?? false; }
}
