import { DatePipe, DecimalPipe } from '@angular/common';

import { HttpErrorResponse } from '@angular/common/http';

import { Component, DestroyRef, computed, inject, signal } from '@angular/core';

import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { FormsModule } from '@angular/forms';

import { finalize, type Observable } from 'rxjs';

import { AuthService } from '../../core/services/auth.service';

import type { Customer } from '../customer/models/customer.model';

import { CustomerService } from '../customer/services/customer.service';

import {
  BillingService,
  type Cart,
  type ProductRow,
  type Payment,
  type Preview,
  type Receipt,
} from './billing.service';

@Component({
  selector: 'app-billing',

  standalone: true,

  imports: [FormsModule, DecimalPipe, DatePipe],

  templateUrl: './billing.html',

  styleUrl: './billing.scss',
})
export class Billing {
  private api = inject(BillingService);

  private customers = inject(CustomerService);

  private auth = inject(AuthService);

  private destroy = inject(DestroyRef);

  private key = 'electromart.pos.pending.v1';

  products = signal<ProductRow[]>([]);

  matches = signal<Customer[]>([]);

  buyer = signal<Customer | null>(null);

  rows: (ProductRow & {
    quantity: number;
    discount: number;
  })[] = [];

  mode: Cart['mode'] = 'CASH';

  preview = signal<Preview | null>(null);

  receipt = signal<Receipt | null>(null);

  pending = signal<Payment | null>(null);

  error = signal('');

  busy = signal(false);

  bill = computed(() => this.receipt()?.bill ?? this.preview()?.bill);

  canDiscount = computed(() => ['SHOP_ADMIN', 'MANAGER'].includes(this.auth.user()?.role ?? ''));

  constructor() {
    const saved = sessionStorage.getItem(this.key);

    if (saved) {
      this.pending.set(JSON.parse(saved));
    } else {
      this.search('');
    }
  }

  // Search available products

  search(term: string): void {
    this.run(
      this.api.products(term),

      (data) => this.products.set(data),
    );
  }

  // Find registered customer

  findCustomer(term: string): void {
    this.run(
      this.customers.list(
        0,

        {
          search: term,
          active: true,
        },
      ),

      (result) => this.matches.set(result.content),
    );
  }

  // Add product to cart

  add(product: ProductRow): void {
    this.error.set('');

    const alreadyExists = this.rows.some((row) => row.id === product.id);

    if (alreadyExists) {
      this.error.set('Already in cart. Change the quantity below.');

      return;
    }

    this.rows.push({
      ...product,

      quantity: Math.min(1, product.stock),

      discount: 0,
    });
  }

  // Prepare cart request

  private cart(): Cart {
    return {
      customerId: this.buyer()?.id ?? null,

      mode: this.mode,

      items: this.rows.map((row) => ({
        productId: row.id,

        quantity: row.quantity,

        discount: row.discount,
      })),
    };
  }

  // Generate bill preview

  review(): void {
    const invalid = this.rows.some(
      (row) =>
        !Number.isFinite(row.quantity) ||
        row.quantity <= 0 ||
        !Number.isFinite(row.discount) ||
        row.discount < 0,
    );

    if (!this.rows.length || invalid) {
      this.error.set('Check quantities and discounts.');

      return;
    }

    this.run(
      this.api.preview(this.cart()),

      (result) => this.preview.set(result),
    );
  }

  // Confirm payment and save bill

  pay(): void {
    if (this.busy() || this.receipt()) {
      return;
    }

    let request = this.pending();

    if (!request) {
      const currentPreview = this.preview();

      if (!currentPreview) {
        return;
      }

      request = {
        cart: this.cart(),

        quoteId: currentPreview.quoteId,

        requestId: crypto.randomUUID(),
      };

      sessionStorage.setItem(
        this.key,

        JSON.stringify(request),
      );

      this.pending.set(request);
    }

    this.run(
      this.api.checkout(request),

      (receipt) => {
        this.receipt.set(receipt);

        this.clearPending();
      },
    );
  }

  // Clear completed checkout request

  private clearPending(): void {
    sessionStorage.removeItem(this.key);

    this.pending.set(null);

    this.preview.set(null);
  }

  // Start new bill

  nextBill(): void {
    this.receipt.set(null);

    this.buyer.set(null);

    this.matches.set([]);

    this.rows = [];

    this.mode = 'CASH';

    this.search('');
  }

  // Print saved receipt

  print(element: HTMLElement): void {
    const tab = window.open('', '_blank');

    if (!tab) {
      this.error.set('Allow pop-ups for printing.');

      return;
    }

    tab.document.title = 'POS-' + this.receipt()?.id;

    tab.document.body.appendChild(element.cloneNode(true));

    const style = tab.document.createElement('style');

    style.textContent = `
      body {
        font: 14px Arial;
      }

      table {
        width: 100%;
      }

      td, th {
        text-align: left;
        padding: 6px;
        border-bottom: 1px solid #ccc;
      }
    `;

    tab.document.head.appendChild(style);

    tab.print();
  }

  // Common API handling

  private run<T>(
    call: Observable<T>,

    done: (data: T) => void,
  ): void {
    if (this.busy()) {
      return;
    }

    this.error.set('');

    this.busy.set(true);

    call
      .pipe(
        takeUntilDestroyed(this.destroy),

        finalize(() => this.busy.set(false)),
      )
      .subscribe({
        next: done,

        error: (error) => {
          if (
            this.pending() &&
            error instanceof HttpErrorResponse &&
            [400, 403, 404, 409].includes(error.status)
          ) {
            this.clearPending();
          }

          this.error.set(
            this.pending()
              ? 'Result unknown. Retry the same bill. Do not collect payment again.'
              : error.error?.message || error.message || 'Request failed',
          );
        },
      });
  }
}
