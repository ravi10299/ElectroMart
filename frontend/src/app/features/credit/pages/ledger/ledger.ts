import { DatePipe, DecimalPipe } from '@angular/common';

import { Component, DestroyRef, inject, signal } from '@angular/core';

import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { FormsModule } from '@angular/forms';

import { finalize, type Observable } from 'rxjs';

import { CreditService } from '../../services/credit.service';

import type { Account, Bill, Ledger, Payment } from '../../models/credit.model';

@Component({
  selector: 'app-credit-ledger',

  standalone: true,

  imports: [FormsModule, DatePipe, DecimalPipe],

  templateUrl: './ledger.html',

  styleUrl: './ledger.scss',
})
export class CreditLedger {
  constructor(private readonly api: CreditService) {}

  private readonly destroy = inject(DestroyRef);

  private readonly key = 'electromart.credit.pending.v1';

  accounts = signal<Account[]>([]);

  ledger = signal<Ledger | null>(null);

  selected = signal<Bill | null>(null);

  pending = signal<{
    id: number;
    payment: Payment;
  } | null>(null);

  busy = signal(false);

  error = signal('');

  message = signal('');

  search = '';

  applied = '';

  page = 0;

  amount: number | null = null;

  mode: Payment['mode'] = 'CASH';

  ngOnInit() {
    const saved = sessionStorage.getItem(this.key);

    if (saved) {
      this.pending.set(JSON.parse(saved));
    } else {
      this.list(0);
    }
  }

  list(page: number, term = this.applied) {
    this.run(
      this.api.search(term, page),

      (rows) => {
        this.search = term;

        this.applied = term;

        this.page = page;

        this.accounts.set(rows);

        this.ledger.set(null);

        this.selected.set(null);
      },
    );
  }

  open(id: number) {
    this.run(
      this.api.ledger(id),

      (result) => {
        this.selected.set(null);

        this.ledger.set(result);
      },
    );
  }

  choose(bill: Bill) {
    this.error.set('');

    this.message.set('');

    this.amount = null;

    this.mode = 'CASH';

    this.selected.set(bill);
  }

  save() {
    const bill = this.selected();

    const account = this.ledger()?.account;

    const amount = this.amount;

    if (!bill || !account || this.busy() || this.pending()) {
      return;
    }

    if (!amount || amount <= 0 || amount > bill.due || !/^\d+(\.\d{1,2})?$/.test(String(amount))) {
      this.error.set('Enter a valid amount up to the bill balance.');

      return;
    }

    const confirmed = confirm(
      'Received ₹' + amount + ' by ' + this.mode + ' for POS-' + bill.saleId + '?',
    );

    if (!confirmed) {
      return;
    }

    const request = {
      id: account.id,

      payment: {
        requestId: crypto.randomUUID(),

        saleId: bill.saleId,

        amount: amount,

        expectedDue: bill.due,

        mode: this.mode,
      },
    };

    sessionStorage.setItem(this.key, JSON.stringify(request));

    this.pending.set(request);

    this.retry();
  }

  retry() {
    const request = this.pending();

    if (!request) {
      return;
    }

    this.run(
      this.api.pay(request.id, request.payment),

      (result) => {
        this.clear();

        this.ledger.set(result);

        this.message.set('Payment recorded for POS-' + request.payment.saleId);
      },
    );
  }

  private clear() {
    sessionStorage.removeItem(this.key);

    this.pending.set(null);

    this.selected.set(null);
  }

  private run<T>(call: Observable<T>, done: (data: T) => void) {
    if (this.busy()) {
      return;
    }

    this.busy.set(true);

    this.message.set('');

    this.error.set('');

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
          if (this.pending() && [400, 403, 404, 409].includes(error.status)) {
            this.clear();
          }

          this.error.set(
            this.pending()
              ? 'Result unknown. Retry the same entry.'
              : error.error?.message || error.message || 'Request failed',
          );
        },
      });
  }
}
