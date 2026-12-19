import { Component } from '@angular/core';

import { RouterLink } from '@angular/router';

import { AuthService } from '../../core/services/auth.service';

import { Sales } from './sales';

@Component({
  selector: 'app-sales-page',

  standalone: true,

  imports: [Sales, RouterLink],

  template: `
    <nav>
      @if (manager()) {
        <a routerLink="/returns"> Sales returns </a>
      }

      @if (manager() || auth.user()?.role === 'ACCOUNTANT') {
        <a routerLink="/expenses"> Shop expenses </a>

        <a routerLink="/reports"> Reports </a>
      }
    </nav>

    <app-sales />
  `,

  styles: [
    `
      nav {
        display: flex;

        gap: 20px;

        flex-wrap: wrap;
      }
    `,
  ],
})
export class SalesPage {
  constructor(public auth: AuthService) {}

  manager(): boolean {
    return ['SHOP_ADMIN', 'MANAGER'].includes(this.auth.user()?.role ?? '');
  }
}
