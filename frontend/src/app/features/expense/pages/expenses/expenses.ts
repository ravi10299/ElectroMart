import { DecimalPipe } from '@angular/common';

import { Component, signal } from '@angular/core';

import { FormsModule } from '@angular/forms';

import { RouterLink } from '@angular/router';

import { OperationsService } from '../../../../core/services/operations.service';

import { AuthService } from '../../../../core/services/auth.service';

import type { Expense, Report } from '../../models/expense.model';

@Component({
  selector: 'app-expenses',

  standalone: true,

  imports: [FormsModule, RouterLink, DecimalPipe],

  providers: [OperationsService],

  templateUrl: './expenses.html',

  styleUrl: '../../../../shared/styles/operations.scss',
})
export class Expenses {
  private key = 'em.expense.pending.v1';

  today = new Date().toLocaleDateString('sv-SE', {
    timeZone: 'Asia/Kolkata',
  });

  month = this.today.slice(0, 7);

  report = signal<Report | null>(null);

  pending = signal<Expense | null>(null);

  message = signal('');

  categories = ['RENT', 'SALARY', 'ELECTRICITY', 'TRANSPORT', 'REPAIR', 'OTHER'];

  form = this.blank();

  constructor(
    public api: OperationsService,

    private auth: AuthService,
  ) {}

  ngOnInit() {
    const saved = sessionStorage.getItem(this.key);

    if (saved) {
      this.pending.set(JSON.parse(saved));
    } else {
      this.load();
    }
  }

  blank(): Expense {
    return {
      requestId: '',

      spentOn: this.today,

      category: 'RENT',

      amount: null,

      mode: 'CASH',

      note: '',
    };
  }

  canCancel(): boolean {
    return ['SHOP_ADMIN', 'MANAGER'].includes(this.auth.user()?.role ?? '');
  }

  async load() {
    this.report.set(null);

    if (this.month) {
      const result = await this.api.call<Report>('/expenses?month=' + this.month + '-01');

      this.report.set(result);
    }
  }

  async save() {
    if (this.api.busy()) {
      return;
    }

    let expense = this.pending();

    this.message.set('');

    if (!expense) {
      if (
        !this.form.spentOn ||
        !this.form.note.trim() ||
        !this.form.amount ||
        this.form.amount <= 0
      ) {
        this.api.error.set('Enter date, positive amount and note.');

        return;
      }

      expense = {
        ...this.form,

        requestId: crypto.randomUUID(),
      };

      sessionStorage.setItem(
        this.key,

        JSON.stringify(expense),
      );

      this.pending.set(expense);
    }

    const saved = await this.api.call<boolean>(
      '/expenses',

      expense,
    );

    if (!saved && !this.api.rejected) {
      return;
    }

    sessionStorage.removeItem(this.key);

    this.pending.set(null);

    if (saved) {
      this.month = expense.spentOn.slice(0, 7);

      this.form = this.blank();

      this.message.set('Expense saved.');

      await this.load();
    }
  }

  async cancel(id: number) {
    const reason = prompt('Why cancel expense #' + id + '?')?.trim();

    if (!reason) {
      return;
    }

    this.message.set('');

    const cancelled = await this.api.call<boolean>(
      '/expenses/' + id + '/cancel',

      { reason },
    );

    if (cancelled) {
      this.message.set('Expense cancelled.');

      await this.load();
    }
  }
}
