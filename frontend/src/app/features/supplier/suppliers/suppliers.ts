import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';

import { CurrencyPipe } from '@angular/common';

import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';

import { HttpErrorResponse } from '@angular/common/http';

import { Observable, finalize } from 'rxjs';

import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { SupplierService } from '../services/supplier.service';

import { SupplierRequest, SupplierResponse, SupplierFilters } from '../models/supplier.model';

import { PageResponse } from '../../../shared/models/page-response.model';

@Component({
  selector: 'app-suppliers',
  standalone: true,
  imports: [ReactiveFormsModule, CurrencyPipe],
  templateUrl: './suppliers.html',
  styleUrl: './suppliers.scss',
})
export class Suppliers implements OnInit {
  private readonly fb = inject(FormBuilder);

  private readonly supplierService = inject(SupplierService);

  private readonly destroyRef = inject(DestroyRef);

  readonly pageData = signal<PageResponse<SupplierResponse> | null>(null);

  readonly selectedSupplier = signal<SupplierResponse | null>(null);

  readonly showForm = signal(false);

  readonly loading = signal(false);

  readonly saving = signal(false);

  readonly busy = computed(() => this.loading() || this.saving());

  readonly listError = signal('');

  readonly actionError = signal('');

  readonly successMessage = signal('');

  private readonly pageSize = 10;

  private appliedFilters: SupplierFilters = {
    search: '',
    active: null,
  };

  // Common Financial Validators

  private readonly amountValidators = [
    Validators.min(0),

    Validators.max(9999999999.99),

    Validators.pattern(/^\d{1,10}(\.\d{1,2})?$/),
  ];

  // Search and Filter Form

  readonly filterForm = this.fb.nonNullable.group({
    search: ['', Validators.maxLength(150)],

    active: this.fb.control<boolean | null>(null),
  });

  // Supplier Form

  readonly supplierForm = this.fb.nonNullable.group({
    supplierCode: [
      '',
      [Validators.required, Validators.pattern(/^[A-Za-z0-9][A-Za-z0-9-]{2,29}$/)],
    ],

    companyName: ['', [Validators.required, Validators.maxLength(150), Validators.pattern(/\S/)]],

    contactPerson: ['', Validators.maxLength(100)],

    phone: ['', Validators.maxLength(20)],

    email: ['', [Validators.email, Validators.maxLength(150)]],

    gstin: ['', Validators.pattern(/^[A-Za-z0-9]{15}$/)],

    pan: ['', Validators.pattern(/^[A-Za-z]{5}[0-9]{4}[A-Za-z]$/)],

    address: ['', Validators.maxLength(255)],

    city: ['', Validators.maxLength(100)],

    state: ['', Validators.maxLength(100)],

    pinCode: ['', Validators.pattern(/^[0-9]{6}$/)],

    openingBalance: this.fb.control<number | null>(0, [
      Validators.required,
      ...this.amountValidators,
    ]),

    creditLimit: this.fb.control<number | null>(null, this.amountValidators),

    paymentTermsDays: this.fb.control<number | null>(0, [
      Validators.required,
      Validators.min(0),
      Validators.max(365),
      Validators.pattern(/^\d+$/),
    ]),
  });

  ngOnInit(): void {
    this.loadSuppliers();
  }

  // Load Suppliers

  loadSuppliers(page: number = 0): void {
    if (this.loading()) {
      return;
    }

    this.loading.set(true);

    this.listError.set('');

    this.supplierService

      .getSuppliers(page, this.pageSize, this.appliedFilters)

      .pipe(
        takeUntilDestroyed(this.destroyRef),

        finalize(() => this.loading.set(false)),
      )

      .subscribe({
        next: (response) => {
          this.pageData.set(response);
        },

        error: (error) => {
          this.pageData.set(null);

          this.listError.set(this.getErrorMessage(error, 'Unable to load suppliers'));
        },
      });
  }

  // Search Suppliers

  searchSuppliers(): void {
    if (this.busy() || this.showForm() || this.filterForm.invalid) {
      return;
    }

    const filters = this.filterForm.getRawValue();

    this.appliedFilters = {
      search: filters.search.trim(),
      active: filters.active,
    };

    this.loadSuppliers(0);
  }

  // Clear Filters

  clearFilters(): void {
    if (this.busy() || this.showForm()) {
      return;
    }

    this.resetFilters();

    this.loadSuppliers(0);
  }

  private resetFilters(): void {
    this.filterForm.reset();

    this.appliedFilters = {
      search: '',
      active: null,
    };
  }

  // Open Create Form

  openCreate(): void {
    if (this.busy() || this.showForm()) {
      return;
    }

    this.clearMessages();

    this.resetEditor();

    this.showForm.set(true);
  }

  // Open Edit Form

  openEdit(supplier: SupplierResponse): void {
    if (this.busy() || this.showForm()) {
      return;
    }

    this.clearMessages();

    this.resetEditor();

    this.selectedSupplier.set(supplier);

    this.supplierForm.reset({
      supplierCode: supplier.supplierCode,

      companyName: supplier.companyName,

      contactPerson: supplier.contactPerson ?? '',

      phone: supplier.phone ?? '',

      email: supplier.email ?? '',

      gstin: supplier.gstin ?? '',

      pan: supplier.pan ?? '',

      address: supplier.address ?? '',

      city: supplier.city ?? '',

      state: supplier.state ?? '',

      pinCode: supplier.pinCode ?? '',

      openingBalance: supplier.openingBalance,

      creditLimit: supplier.creditLimit,

      paymentTermsDays: supplier.paymentTermsDays,
    });

    this.supplierForm.controls.supplierCode.disable();

    this.supplierForm.controls.openingBalance.disable();

    this.showForm.set(true);
  }

  // Create or Update Supplier

  saveSupplier(): void {
    if (this.busy() || !this.showForm()) {
      return;
    }

    this.clearMessages();

    if (this.supplierForm.invalid) {
      this.supplierForm.markAllAsTouched();

      this.actionError.set('Please correct the highlighted fields');

      return;
    }

    const form = this.supplierForm.getRawValue();

    if (form.openingBalance === null || form.paymentTermsDays === null) {
      this.actionError.set('Please complete all required fields');

      return;
    }

    const request: SupplierRequest = {
      supplierCode: form.supplierCode.trim().toUpperCase(),

      companyName: form.companyName.trim(),

      contactPerson: form.contactPerson.trim() || null,

      phone: form.phone.trim() || null,

      email: form.email.trim().toLowerCase() || null,

      gstin: form.gstin.trim().toUpperCase() || null,

      pan: form.pan.trim().toUpperCase() || null,

      address: form.address.trim() || null,

      city: form.city.trim() || null,

      state: form.state.trim() || null,

      pinCode: form.pinCode.trim() || null,

      openingBalance: form.openingBalance,

      creditLimit: form.creditLimit,

      paymentTermsDays: form.paymentTermsDays,
    };

    const selected = this.selectedSupplier();

    if (selected) {
      this.runMutation(
        this.supplierService.updateSupplier(selected.id, request),

        'Supplier updated successfully',
      );
    } else {
      this.runMutation(
        this.supplierService.createSupplier(request),

        'Supplier created successfully',

        true,
      );
    }
  }

  // Activate or Deactivate Supplier

  toggleStatus(supplier: SupplierResponse): void {
    if (this.busy() || this.showForm()) {
      return;
    }

    const action = supplier.active ? 'deactivate' : 'activate';

    const confirmed = window.confirm(
      `Are you sure you want to ${action} "${supplier.companyName}"?`,
    );

    if (!confirmed) {
      return;
    }

    this.runMutation(
      this.supplierService.updateStatus(
        supplier.id,

        { active: !supplier.active },
      ),

      `Supplier ${action}d successfully`,
    );
  }

  // Previous Page

  previousPage(): void {
    const result = this.pageData();

    if (result && !result.first && !this.busy() && !this.showForm()) {
      this.loadSuppliers(result.page - 1);
    }
  }

  // Next Page

  nextPage(): void {
    const result = this.pageData();

    if (result && !result.last && !this.busy() && !this.showForm()) {
      this.loadSuppliers(result.page + 1);
    }
  }

  // Close Form

  closeForm(): void {
    if (this.saving()) {
      return;
    }

    this.resetEditor();

    this.clearMessages();
  }

  // Common Mutation Handler

  private runMutation(
    request: Observable<SupplierResponse>,

    message: string,

    clearFiltersOnSuccess: boolean = false,
  ): void {
    if (this.busy()) {
      return;
    }

    this.clearMessages();

    this.saving.set(true);

    request

      .pipe(
        takeUntilDestroyed(this.destroyRef),

        finalize(() => this.saving.set(false)),
      )

      .subscribe({
        next: () => {
          this.resetEditor();

          if (clearFiltersOnSuccess) {
            this.resetFilters();
          }

          this.successMessage.set(message);

          this.loadSuppliers(0);
        },

        error: (error) => {
          this.actionError.set(
            this.getErrorMessage(error, 'Unable to complete supplier operation'),
          );
        },
      });
  }

  // Reset Editor

  private resetEditor(): void {
    this.showForm.set(false);

    this.selectedSupplier.set(null);

    this.supplierForm.controls.supplierCode.enable();

    this.supplierForm.controls.openingBalance.enable();

    this.supplierForm.reset({
      openingBalance: 0,

      creditLimit: null,

      paymentTermsDays: 0,
    });
  }

  // Clear Messages

  private clearMessages(): void {
    this.actionError.set('');

    this.successMessage.set('');
  }

  // API Error Handling

  private getErrorMessage(error: unknown, fallback: string): string {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 0) {
        return 'Unable to connect to backend';
      }

      if (error.status === 403) {
        return 'You do not have permission for this operation';
      }

      if (typeof error.error?.message === 'string') {
        return error.error.message;
      }
    }

    return fallback;
  }
}
