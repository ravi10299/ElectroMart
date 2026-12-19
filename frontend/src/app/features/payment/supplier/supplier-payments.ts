import { Component, computed, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { OperationsService } from '../../../core/services/operations.service';
import type { Bill, Book, Payment, Receipt, Source } from '../models/payable.model';

@Component({
  selector: 'app-supplier-payments',
  standalone: true,
  imports: [FormsModule],
  providers: [OperationsService],
  templateUrl: './supplier-payments.html',
  styleUrl: './supplier-payments.scss',
})
export class SupplierPayments {
  readonly path = '/supplier-payments';
  readonly money = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR' });
  book = signal<Book | null>(null);
  vendor = signal(0);
  selected = signal(0);
  note = signal('');
  adding = false;
  source: Source | null = null;
  number = '';
  date = '';
  total: number | null = null;
  prior: number | null = null;
  amount: number | null = null;
  mode = 'CASH';
  reference = '';
  retry = signal<Payment | null>(null);

  constructor(public api: OperationsService) {}

  vendors = computed(() =>
    Array.from(new Map((this.book()?.bills ?? []).map((b) => [b.supplierId, b.supplier] as const))),
  );
  bills = computed(() =>
    (this.book()?.bills ?? []).filter((b) => !this.vendor() || b.supplierId === this.vendor()),
  );
  current = computed(() => this.bills().find((b) => b.id === this.selected()));
  history = computed(() =>
    (this.book()?.receipts ?? []).filter((r) => r.invoiceId === this.selected()),
  );
  outstanding = computed(
    () => this.bills().reduce((sum, b) => sum + Math.round(b.due * 100), 0) / 100,
  );

  ngOnInit() {
    this.load();
  }

  async load() {
    if (this.api.busy()) return;
    const data = await this.api.call<Book>(this.path);
    this.book.set(data);
    if (data) {
      this.retry.set(null);
      this.choose(null);
      this.select(this.current()?.id ?? this.bills()[0]?.id ?? 0);
    }
  }

  select(id: number) {
    this.selected.set(id);
    this.amount = null;
    this.reference = '';
    this.mode = 'CASH';
  }

  choose(s: Source | null) {
    this.source = s;
    this.number = s?.number ?? '';
    this.date = s?.date ?? '';
    this.total = s?.total ?? null;
    this.prior = s?.paid ?? null;
  }

  valid(n: number | null): n is number {
    return n !== null && Number.isFinite(n) && n >= 0 && n < 1e12 && Number(n.toFixed(2)) === n;
  }

  async open() {
    if (this.api.busy() || this.retry()) return;
    const s = this.source;
    if (
      !s ||
      !this.number.trim() ||
      !this.date ||
      !this.valid(this.total) ||
      !this.total ||
      !this.valid(this.prior) ||
      this.prior > this.total
    ) {
      this.note.set('Check source, invoice, date, total and prior paid. Enter 0 if unpaid.');
      return;
    }
    if (
      !confirm(
        'Register ' +
          this.number +
          ' for ' +
          s.supplier +
          '? Outstanding ' +
          this.money.format(this.total - this.prior),
      )
    )
      return;
    this.note.set('');
    const ok = await this.api.call<boolean>(this.path + '/invoices', {
      type: s.type,
      sourceId: s.sourceId,
      supplierId: s.supplierId,
      number: this.number.trim(),
      date: this.date,
      total: this.total,
      prior: this.prior,
    });
    if (!ok) return;
    const no = this.number.trim().toUpperCase();
    this.adding = false;
    this.vendor.set(s.supplierId);
    this.note.set('Invoice registered.');
    await this.load();
    const bill = this.bills().find((b) => b.number === no);
    if (bill) this.select(bill.id);
  }

  async record(b: Bill) {
    if (this.api.busy() || this.retry()) return;
    if (
      !this.valid(this.amount) ||
      this.amount <= 0 ||
      this.amount > b.due ||
      (this.mode !== 'CASH' && !this.reference.trim())
    ) {
      this.note.set('Check the amount and transaction reference.');
      return;
    }
    if (
      !confirm(
        'Record ' +
          this.money.format(this.amount) +
          ' already paid to ' +
          b.supplier +
          ' for ' +
          b.number +
          ' by ' +
          this.mode +
          '?',
      )
    )
      return;
    this.retry.set({
      requestId: crypto.randomUUID(),
      invoiceId: b.id,
      expectedDue: b.due,
      amount: this.amount,
      mode: this.mode,
      reference: this.mode === 'CASH' ? '' : this.reference.trim(),
    });
    await this.send();
  }

  async send() {
    const request = this.retry();
    if (!request || this.api.busy()) return;
    this.note.set('');
    const receipt = await this.api.call<Receipt>(this.path, request);
    if (!receipt) {
      if (this.api.rejected) this.retry.set(null);
      else this.note.set('Result unknown. Retry the same request or refresh to check history.');
      return;
    }
    this.retry.set(null);
    this.note.set('Saved SP-' + receipt.id + ' · Balance ' + this.money.format(receipt.balance));
    this.book.set(null);
    await this.load();
  }

  print(b: Bill, r: Receipt) {
    const w = window.open('', '_blank');
    if (!w) {
      this.note.set('Allow pop-ups to print.');
      return;
    }
    const doc = w.document;
    doc.title = 'Supplier payment SP-' + r.id;
    const lines = [
      'ElectroMart | Supplier payment SP-' + r.id,
      'Recorded ' + r.time.slice(0, 19).replace('T', ' '),
      'Supplier #' + b.supplierId + ' · ' + b.supplier,
      'Invoice ' + b.number + ' · ' + b.date,
      'Amount ' + this.money.format(r.amount),
      'Mode ' + r.mode + ' · Ref ' + (r.reference ?? '—'),
      'Balance after payment ' + this.money.format(r.balance),
      'Recorded by user #' + r.actorId,
      'Internal payment record',
    ];
    doc.body.style.cssText = 'font:16px/1.6 Arial;padding:30px;color:#142b47';
    lines.forEach((line, i) => {
      const el = doc.createElement(i === 0 ? 'h2' : 'p');
      el.textContent = line;
      doc.body.append(el);
    });
    w.focus();
    w.print();
  }
}
