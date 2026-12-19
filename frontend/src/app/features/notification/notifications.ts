import { Component, computed, DestroyRef, Input, signal } from '@angular/core';

import { DatePipe, DecimalPipe } from '@angular/common';

import { RouterLink } from '@angular/router';

import { interval } from 'rxjs';

import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { AuthService } from '../../core/services/auth.service';

import { OperationsService } from '../../core/services/operations.service';

import type { AlertFeed, AlertItem } from './models/notification.model';

@Component({
  selector: 'app-notifications',

  standalone: true,

  imports: [RouterLink, DatePipe, DecimalPipe],

  providers: [OperationsService],

  templateUrl: './notifications.html',

  styleUrl: './notifications.scss',
})
export class Notifications {
  @Input() compact = false;

  feed = signal<AlertFeed | null>(null);

  tab = signal('All');

  search = signal('');

  page = signal(0);

  size = 6;

  labels = {
    OUT: 'Out of stock',
    LOW: 'Low stock',
    DUE: 'Payment pending',
  };

  money = new Intl.NumberFormat('en-IN', {
    style: 'currency',
    currency: 'INR',
  });

  constructor(
    private auth: AuthService,
    public api: OperationsService,
    private destroy: DestroyRef,
  ) {}

  allowed = computed(() =>
    ['SHOP_ADMIN', 'MANAGER', 'ACCOUNTANT'].includes(this.auth.user()?.role ?? ''),
  );

  tabs = computed(() =>
    this.auth.user()?.role === 'ACCOUNTANT'
      ? ['All', 'Unread', 'Payments']
      : ['All', 'Unread', 'Stock', 'Payments'],
  );

  filtered = computed(() => {
    const q = this.search().trim().toLowerCase();

    const tab = this.tab();

    return (this.feed()?.items ?? []).filter((a) => {
      const matches =
        tab === 'All' ||
        (tab === 'Unread' && !a.seen) ||
        (tab === 'Stock' && a.kind !== 'DUE') ||
        (tab === 'Payments' && a.kind === 'DUE');

      return matches && (a.title + ' ' + a.code).toLowerCase().includes(q);
    });
  });

  pages = computed(() => Math.max(1, Math.ceil(this.filtered().length / this.size)));

  rows = computed(() =>
    this.filtered().slice(this.page() * this.size, (this.page() + 1) * this.size),
  );

  pending = computed(() => this.rows().filter((item) => !item.seen));

  ngOnInit(): void {
    if (!this.allowed()) {
      return;
    }

    this.load();

    interval(60000)
      .pipe(takeUntilDestroyed(this.destroy))
      .subscribe(() => {
        if (!document.hidden) {
          this.load();
        }
      });
  }

  async load(mark: AlertItem[] = []): Promise<void> {
    if (!this.allowed() || this.api.busy()) {
      return;
    }

    const base = '/notifications';

    const result = mark.length
      ? await this.api.call<AlertFeed>(base + '/read', {
          keys: mark.map((item) => item.key),
        })
      : await this.api.call<AlertFeed>(base + '?summary=' + this.compact);

    this.feed.set(result);

    this.page.set(Math.min(this.page(), this.pages() - 1));
  }
}
