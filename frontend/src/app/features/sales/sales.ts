import { DatePipe, DecimalPipe } from '@angular/common';

import { Component, DestroyRef, inject, signal } from '@angular/core';

import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { FormsModule } from '@angular/forms';

import { finalize, type Observable } from 'rxjs';

import type { Receipt } from '../billing/billing.service';

import { SalesService, type Filters, type SalesPage } from './sales.service';

const empty: Filters = {
  search: '',
  from: '',
  to: '',
  mode: '',
};

@Component({
  selector: 'app-sales',
  standalone: true,

  imports: [FormsModule, DatePipe, DecimalPipe],

  templateUrl: './sales.html',
  styleUrl: './sales.scss',
})
export class Sales {
  private api = inject(SalesService);

  private destroy = inject(DestroyRef);

  private applied = { ...empty };

  filters = { ...empty };

  result = signal<SalesPage | null>(null);

  receipt = signal<Receipt | null>(null);

  busy = signal(false);

  error = signal('');

  ngOnInit() {
    this.apply();
  }

  apply() {
    const filters = this.filters;

    if (filters.from && filters.to && filters.from > filters.to) {
      this.error.set('From date must be on or before To date.');

      return;
    }

    this.applied = { ...filters };

    this.result.set(null);

    this.load(0);
  }

  reset() {
    this.filters = { ...empty };

    this.apply();
  }

  load(page: number) {
    this.filters = { ...this.applied };

    this.run(
      this.api.list(this.applied, page),

      (data) => {
        this.result.set(data);
      },
    );
  }

  view(id: number) {
    this.run(
      this.api.receipt(id),

      (data) => {
        this.receipt.set(data);
      },
    );
  }

  back() {
    this.error.set('');

    this.receipt.set(null);
  }

  print(paper: HTMLElement) {
    const tab = window.open('', '_blank');

    if (!tab) {
      this.error.set('Allow pop-ups to print the receipt.');

      return;
    }

    this.error.set('');

    tab.document.title = 'POS-' + this.receipt()?.id;

    const style = tab.document.createElement('style');

    style.textContent = `
      body {
        font: 14px Arial;
      }

      table {
        width: 100%;
        border-collapse: collapse;
      }

      th, td {
        text-align: left;
        padding: 5px;
        border-bottom: 1px solid #ccc;
      }

      tr {
        break-inside: avoid;
      }
    `;

    tab.document.head.appendChild(style);

    tab.document.body.appendChild(paper.cloneNode(true));

    tab.print();
  }

  private run<T>(call: Observable<T>, done: (data: T) => void) {
    if (this.busy()) {
      return;
    }

    this.error.set('');

    this.busy.set(true);

    call
      .pipe(
        takeUntilDestroyed(this.destroy),

        finalize(() => {
          this.busy.set(false);
        }),
      )
      .subscribe({
        next: done,

        error: (error) => {
          this.error.set(error.error?.message || error.message || 'Request failed');
        },
      });
  }
}
