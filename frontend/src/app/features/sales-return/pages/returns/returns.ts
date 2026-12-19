import { DatePipe, DecimalPipe } from '@angular/common';

import { Component, signal } from '@angular/core';

import { FormsModule } from '@angular/forms';

import { RouterLink } from '@angular/router';

import { OperationsService } from '../../../../core/services/operations.service';

import type { Approval, Detail, Quote, ReturnForm } from '../../models/return.model';

@Component({
  selector: 'app-returns',

  standalone: true,

  imports: [FormsModule, RouterLink, DatePipe, DecimalPipe],

  providers: [OperationsService],

  templateUrl: './returns.html',

  styleUrl: '../../../../shared/styles/operations.scss',
})
export class Returns {
  private key = 'em.return.pending.v1';

  term = '';

  data = signal<Detail | null>(null);

  approval = signal<Approval | null>(null);

  pending = signal(false);

  message = signal('');

  form: ReturnForm = this.blank();

  constructor(public api: OperationsService) {
    const saved = sessionStorage.getItem(this.key);

    if (saved) {
      this.approval.set(JSON.parse(saved));

      this.pending.set(true);
    }
  }

  blank(): ReturnForm {
    return {
      requestId: '',

      productId: 0,

      quantity: 1,

      restock: false,

      mode: 'CASH',

      reason: '',
    };
  }

  async find() {
    const id = this.term.trim().replace(/^POS-/i, '');

    this.data.set(null);

    this.message.set('');

    this.form = this.blank();

    if (!/^[1-9]\d*$/.test(id)) {
      this.api.error.set('Enter a bill number like POS-1.');

      return;
    }

    const result = await this.api.call<Detail>('/returns/' + id);

    this.data.set(result);
  }

  remaining(productId: number, sold: number): number {
    const entries = this.data()?.history ?? [];

    const used = entries

      .filter((entry) => entry.productId === productId)

      .reduce((sum, entry) => sum + entry.quantity, 0);

    return Number((sold - used).toFixed(3));
  }

  async preview() {
    const id = this.data()?.receipt.id;

    if (!id || !this.form.productId || !this.form.reason.trim() || !(this.form.quantity > 0)) {
      this.api.error.set('Select a product, quantity and reason.');

      return;
    }

    const form = {
      ...this.form,

      requestId: crypto.randomUUID(),
    };

    this.message.set('');

    const quote = await this.api.call<Quote>(
      '/returns/' + id + '/preview',

      form,
    );

    if (quote) {
      this.approval.set({
        id,
        form,
        quote,
      });
    }
  }

  async save() {
    const approval = this.approval();

    if (!approval || this.api.busy()) {
      return;
    }

    sessionStorage.setItem(
      this.key,

      JSON.stringify(approval),
    );

    this.pending.set(true);

    const result = await this.api.call<Detail>(
      '/returns/' + approval.id + '?revision=' + approval.quote.revision,

      approval.form,
    );

    if (!result && !this.api.rejected) {
      return;
    }

    sessionStorage.removeItem(this.key);

    this.pending.set(false);

    this.approval.set(null);

    this.form = this.blank();

    this.data.set(result);

    this.term = 'POS-' + approval.id;

    this.message.set(
      result ? 'Return saved. Check history below.' : 'Reload bill before trying again.',
    );
  }
}
