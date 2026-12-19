import { Component, computed, signal } from '@angular/core';

import { DatePipe, DecimalPipe } from '@angular/common';

import { RouterLink } from '@angular/router';

import { AuthService } from '../../core/services/auth.service';

import { OperationsService } from '../../core/services/operations.service';

import { NAVIGATION_ITEMS } from '../../core/constants/navigation.constants';

import type { DashboardData } from './models/dashboard.model';

@Component({
  selector: 'app-dashboard',
  standalone: true,

  imports: [RouterLink, DatePipe, DecimalPipe],

  providers: [OperationsService],

  templateUrl: './dashboard.html',
  styleUrl: './dashboard.scss',
})
export class Dashboard {
  data = signal<DashboardData | null>(null);

  selected = signal(5);

  money = new Intl.NumberFormat('en-IN', {
    style: 'currency',
    currency: 'INR',
    minimumFractionDigits: 0,
    maximumFractionDigits: 2,
  });

  short = new Intl.NumberFormat('en-IN', {
    notation: 'compact',
    maximumFractionDigits: 2,
  });

  colors = ['#255dea', '#11ad90', '#9867e8', '#f4a629', '#e85779'];

  constructor(
    private auth: AuthService,
    public api: OperationsService,
  ) {}

  finance = computed(() =>
    ['SHOP_ADMIN', 'MANAGER', 'ACCOUNTANT'].includes(this.auth.user()?.role ?? ''),
  );

  links = computed(() =>
    NAVIGATION_ITEMS.filter(
      (item) =>
        item.path !== 'dashboard' && item.roles.some((role) => role === this.auth.user()?.role),
    ),
  );

  can(path: string): boolean {
    return this.links().some((item) => item.path === path);
  }

  ngOnInit(): void {
    this.load();
  }

  async load(): Promise<void> {
    if (!this.finance() || this.api.busy()) {
      return;
    }

    this.selected.set(5);

    this.data.set(await this.api.call<DashboardData>('/dashboard'));
  }

  mix = computed(() => {
    const rows = this.data()?.modes ?? [];

    const total = rows.reduce((sum, item) => sum + item.amount, 0);

    let end = 0;

    const parts = rows.map((item, index) => {
      const start = end;

      end += total ? (item.amount * 100) / total : 0;

      return this.colors[index % this.colors.length] + ' ' + start + '% ' + end + '%';
    });

    return {
      total,
      fill: total ? 'conic-gradient(' + parts.join(',') + ')' : '#edf1f8',
    };
  });

  chart = computed(() => {
    const rows = this.data()?.trend ?? [];

    const values = rows.flatMap((item) => [item.sales, item.expenses]);

    const min = Math.min(0, ...values);

    const max = Math.max(0, ...values);

    const step = 10 ** Math.floor(Math.log10((max - min || 1) / 4));

    const floor = Math.floor(min / step) * step;

    const ceil = Math.ceil(max / step) * step || (min < 0 ? 0 : 1);

    const y = (value: number) => (100 * (ceil - value)) / (ceil - floor);

    const points = rows.map((item, index) => ({
      ...item,
      x: index * 20,
      a: y(item.sales),
      b: y(item.expenses),
    }));

    return {
      points,

      zero: y(0),

      ticks: [0, 1, 2, 3, 4].map((i) => ceil - (i * (ceil - floor)) / 4),

      sales: points.map((p) => p.x + ',' + p.a).join(' '),

      spent: points.map((p) => p.x + ',' + p.b).join(' '),
    };
  });
}
