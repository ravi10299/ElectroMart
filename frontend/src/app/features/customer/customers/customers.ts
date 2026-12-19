import { DecimalPipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { finalize, of, switchMap, type Observable } from 'rxjs';

import { AuthService } from '../../../core/services/auth.service';
import type { PageResponse } from '../../../shared/models/page-response.model';
import type { Customer, CustomerFilters, CustomerRequest } from '../models/customer.model';
import { CustomerService } from '../services/customer.service';

type View = 'list' | 'create' | 'profile' | 'edit';

@Component({
  selector: 'app-customers',
  standalone: true,
  imports: [ReactiveFormsModule, DecimalPipe],
  templateUrl: './customers.html',
  styleUrl: './customers.scss',
})
export class Customers implements OnInit {
  private readonly api = inject(CustomerService);
  private readonly auth = inject(AuthService);
  private readonly fb = inject(FormBuilder);
  private readonly destroyRef = inject(DestroyRef);

  readonly view = signal<View>('list');
  readonly page = signal<PageResponse<Customer> | null>(null);
  readonly selected = signal<Customer | null>(null);
  readonly busy = signal(false);
  readonly confirmStatus = signal(false);
  readonly error = signal('');
  readonly success = signal('');
  readonly canManage = computed(() => {
    const role = this.auth.user()?.role;
    return role === 'SHOP_ADMIN' || role === 'MANAGER';
  });

  readonly filters = this.fb.nonNullable.group({
    search: [''],
    active: this.fb.control<boolean | null>(null),
  });

  readonly form = this.fb.nonNullable.group({
    name: ['', [Validators.required, Validators.pattern(/\S/), Validators.maxLength(120)]],
    phone: ['', [Validators.required, Validators.pattern(/^[0-9]{10}$/)]],
    email: ['', [Validators.email, Validators.maxLength(150)]],
    businessName: ['', Validators.maxLength(120)],
    gstin: ['', Validators.pattern(/^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$/i)],
    address: ['', Validators.maxLength(300)],
    creditLimit: [
      0,
      [Validators.required, Validators.min(0), Validators.pattern(/^\d{1,12}(\.\d{1,2})?$/)],
    ],
  });

  private applied: CustomerFilters = { search: '', active: null };

  ngOnInit(): void {
    this.search();
  }

  search(): void {
    if (this.busy()) return;
    const values = this.filters.getRawValue();
    this.applied = {
      search: values.search.trim(),
      active: this.canManage() ? values.active : true,
    };
    this.load();
  }

  resetFilters(): void {
    if (this.busy()) return;
    this.filters.reset();
    this.search();
  }

  load(index = 0): void {
    if (this.busy() || index < 0) return;
    this.page.set(null);
    const rows = this.api.list(index, this.applied).pipe(
      switchMap((result) => {
        // Deactivation can remove the last row from a filtered page.
        if (index > 0 && !result.content.length) {
          return this.api.list(Math.max(0, result.totalPages - 1), this.applied);
        }
        return of(result);
      }),
    );
    this.run(rows, (result) => this.page.set(result));
  }

  open(id: number): void {
    if (this.busy()) return;
    this.run(this.api.get(id), (customer) => this.showProfile(customer));
  }

  private showProfile(customer: Customer): void {
    this.selected.set(customer);
    this.confirmStatus.set(false);
    this.view.set('profile');
  }

  backToList(): void {
    if (this.busy()) return;
    this.selected.set(null);
    this.confirmStatus.set(false);
    this.view.set('list');
    this.filters.setValue(this.applied);
    this.load(this.page()?.page ?? 0);
  }

  add(): void {
    if (this.busy()) return;
    this.clearMessages();
    this.selected.set(null);
    this.form.reset();
    this.view.set('create');
  }

  edit(customer: Customer): void {
    if (this.busy() || !this.canManage()) return;
    this.clearMessages();
    this.form.reset({
      name: customer.name,
      phone: customer.phone,
      email: customer.email ?? '',
      businessName: customer.businessName ?? '',
      gstin: customer.gstin ?? '',
      address: customer.address ?? '',
      creditLimit: customer.creditLimit,
    });
    this.view.set('edit');
  }

  cancel(): void {
    if (this.busy()) return;
    this.clearMessages();
    const customer = this.selected();
    if (customer) this.showProfile(customer);
    else this.backToList();
  }

  save(): void {
    if (this.busy()) return;
    const customer = this.selected();
    if (customer && !this.canManage()) return;
    this.clearMessages();
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      return;
    }

    const value = this.form.getRawValue();
    const request: CustomerRequest = {
      name: value.name.trim(),
      phone: value.phone.trim(),
      email: value.email.trim() || null,
      businessName: value.businessName.trim() || null,
      gstin: value.gstin.trim().toUpperCase() || null,
      address: value.address.trim() || null,
      creditLimit: this.canManage() ? value.creditLimit : 0,
    };

    const operation = customer
      ? this.api.update(customer.id, { ...request, version: customer.version })
      : this.api.create(request);

    this.run(operation, (saved) => {
      this.showProfile(saved);
      this.success.set(customer ? 'Customer details updated.' : 'Customer added.');
    });
  }

  changeStatus(customer: Customer): void {
    if (this.busy() || !this.canManage() || !this.confirmStatus()) return;
    this.run(this.api.setStatus(customer), (saved) => {
      this.showProfile(saved);
      this.success.set(saved.active ? 'Customer activated.' : 'Customer deactivated.');
    });
  }

  private clearMessages(): void {
    this.error.set('');
    this.success.set('');
  }

  private run<T>(operation: Observable<T>, done: (result: T) => void): void {
    this.clearMessages();
    this.busy.set(true);
    operation
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.busy.set(false)),
      )
      .subscribe({
        next: done,
        error: (err: unknown) => {
          this.confirmStatus.set(false);
          if (err instanceof HttpErrorResponse) {
            if (err.status === 0) {
              this.error.set('Connection lost. Check the list before retrying a save.');
            } else if (err.status === 403) {
              this.error.set('You do not have permission for this action.');
            } else {
              this.error.set(err.error?.message || 'Customer request failed. Please try again.');
            }
          } else {
            this.error.set(err instanceof Error ? err.message : 'Customer request failed.');
          }
        },
      });
  }
}
