import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';

import { CurrencyPipe } from '@angular/common';

import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';

import { HttpErrorResponse } from '@angular/common/http';

import { Observable, finalize } from 'rxjs';

import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { AuthService } from '../../../core/services/auth.service';

import { PageResponse } from '../../../shared/models/page-response.model';

import { ProductService } from '../services/product.service';

import {
  ProductRequest,
  ProductResponse,
  ProductOptionsResponse,
  ProductFilters,
  ProductUnit,
} from '../models/product.model';

@Component({
  selector: 'app-products',
  standalone: true,
  imports: [ReactiveFormsModule, CurrencyPipe],
  templateUrl: './products.html',
  styleUrl: './products.scss',
})
export class Products implements OnInit {
  private readonly fb = inject(FormBuilder);

  private readonly productService = inject(ProductService);

  private readonly authService = inject(AuthService);

  private readonly destroyRef = inject(DestroyRef);

  readonly pageData = signal<PageResponse<ProductResponse> | null>(null);

  readonly options = signal<ProductOptionsResponse | null>(null);

  readonly selectedProduct = signal<ProductResponse | null>(null);

  readonly showForm = signal(false);

  readonly loading = signal(false);

  readonly saving = signal(false);

  readonly optionsLoading = signal(false);

  readonly listError = signal('');

  readonly optionsError = signal('');

  readonly actionError = signal('');

  readonly successMessage = signal('');

  readonly busy = computed(() => this.loading() || this.saving() || this.optionsLoading());

  readonly canManage = computed(() => {
    const role = this.authService.user()?.role;

    return role === 'SHOP_ADMIN' || role === 'MANAGER';
  });

  readonly hasActiveCategory = computed(
    () => this.options()?.categories.some((category) => category.active) ?? false,
  );

  private readonly pageSize = 10;

  private appliedFilters: ProductFilters = {
    search: '',

    categoryId: null,

    brandId: null,

    active: null,
  };

  // Price Field Configuration

  readonly priceFields = [
    {
      key: 'purchasePrice',
      label: 'Purchase Price (₹)',
    },
    {
      key: 'wholesalePrice',
      label: 'Wholesale Price (₹)',
    },
    {
      key: 'retailPrice',
      label: 'Retail Price (₹)',
    },
    {
      key: 'mrp',
      label: 'MRP (₹)',
    },
  ] as const;

  // Common Price Validators

  private readonly priceValidators = [
    Validators.required,

    Validators.min(0),

    Validators.max(9999999999.99),

    Validators.pattern(/^\d{1,10}(\.\d{1,2})?$/),
  ];

  // Search And Filter Form

  readonly filterForm = this.fb.nonNullable.group({
    search: ['', Validators.maxLength(150)],

    categoryId: this.fb.control<number | null>(null),

    brandId: this.fb.control<number | null>(null),

    active: this.fb.control<boolean | null>(null),
  });

  // Product Form

  readonly productForm = this.fb.nonNullable.group({
    name: ['', [Validators.required, Validators.maxLength(150), Validators.pattern(/\S/)]],

    sku: ['', [Validators.required, Validators.pattern(/^[A-Za-z0-9][A-Za-z0-9._-]{0,59}$/)]],

    barcode: ['', Validators.maxLength(64)],

    modelNumber: ['', Validators.maxLength(100)],

    description: ['', Validators.maxLength(500)],

    categoryId: this.fb.control<number | null>(null, Validators.required),

    brandId: this.fb.control<number | null>(null),

    hsnCode: ['', Validators.pattern(/^(?:\d{4}|\d{6}|\d{8})$/)],

    gstRate: this.fb.control<number | null>(null, [
      Validators.required,
      Validators.min(0),
      Validators.max(100),
      Validators.pattern(/^\d{1,3}(\.\d{1,2})?$/),
    ]),

    purchasePrice: this.fb.control<number | null>(null, this.priceValidators),

    retailPrice: this.fb.control<number | null>(null, this.priceValidators),

    wholesalePrice: this.fb.control<number | null>(null, this.priceValidators),

    mrp: this.fb.control<number | null>(null, this.priceValidators),

    unit: this.fb.nonNullable.control<ProductUnit>('PCS', Validators.required),

    lowStockLimit: this.fb.control<number | null>(0, [
      Validators.required,
      Validators.min(0),
      Validators.pattern(/^\d{1,9}(\.\d{1,3})?$/),
    ]),

    warrantyMonths: this.fb.control<number | null>(0, [
      Validators.required,
      Validators.min(0),
      Validators.max(1200),
      Validators.pattern(/^\d+$/),
    ]),
  });

  ngOnInit(): void {
    this.loadOptions();

    this.loadProducts();
  }

  // Load Dropdown Options

  loadOptions(): void {
    if (this.optionsLoading()) {
      return;
    }

    this.optionsLoading.set(true);

    this.optionsError.set('');

    this.productService
      .getOptions()

      .pipe(
        takeUntilDestroyed(this.destroyRef),

        finalize(() => this.optionsLoading.set(false)),
      )

      .subscribe({
        next: (options) => {
          this.options.set(options);
        },

        error: (error) => {
          this.optionsError.set(
            this.getErrorMessage(error, 'Unable to load categories and brands'),
          );
        },
      });
  }

  // Load Product List

  loadProducts(page: number = 0): void {
    if (this.loading()) {
      return;
    }

    this.loading.set(true);

    this.listError.set('');

    this.productService

      .getProducts(page, this.pageSize, this.appliedFilters)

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

          this.listError.set(this.getErrorMessage(error, 'Unable to load products'));
        },
      });
  }

  // Apply Filters

  searchProducts(): void {
    if (this.busy() || this.showForm() || this.filterForm.invalid) {
      return;
    }

    const filters = this.filterForm.getRawValue();

    this.appliedFilters = {
      ...filters,

      search: filters.search.trim(),
    };

    this.loadProducts(0);
  }

  clearFilters(): void {
    if (this.busy() || this.showForm()) {
      return;
    }

    this.resetFilters();

    this.loadProducts(0);
  }

  private resetFilters(): void {
    this.filterForm.reset();

    this.appliedFilters = {
      search: '',

      categoryId: null,

      brandId: null,

      active: null,
    };
  }

  // Open Create Form

  openCreate(): void {
    if (
      this.busy() ||
      this.showForm() ||
      !this.canManage() ||
      !this.options() ||
      !this.hasActiveCategory()
    ) {
      return;
    }

    this.clearMessages();

    this.resetEditor();

    this.showForm.set(true);
  }

  // Open Edit Form

  openEdit(product: ProductResponse): void {
    if (this.busy() || this.showForm() || !this.canManage() || !this.options()) {
      return;
    }

    this.clearMessages();

    this.resetEditor();

    this.selectedProduct.set(product);

    this.productForm.reset({
      name: product.name,

      sku: product.sku,

      barcode: product.barcode ?? '',

      modelNumber: product.modelNumber ?? '',

      description: product.description ?? '',

      categoryId: product.categoryId,

      brandId: product.brandId,

      hsnCode: product.hsnCode ?? '',

      gstRate: product.gstRate,

      purchasePrice: product.purchasePrice,

      retailPrice: product.retailPrice,

      wholesalePrice: product.wholesalePrice,

      mrp: product.mrp,

      unit: product.unit,

      lowStockLimit: product.lowStockLimit,

      warrantyMonths: product.warrantyMonths,
    });

    this.productForm.controls.unit.disable();

    this.showForm.set(true);
  }

  // Save Product

  saveProduct(): void {
    if (this.busy() || !this.showForm() || !this.canManage()) {
      return;
    }

    this.clearMessages();

    if (this.productForm.invalid) {
      this.productForm.markAllAsTouched();

      this.actionError.set('Please correct the highlighted fields');

      return;
    }

    const form = this.productForm.getRawValue();

    if (
      form.categoryId === null ||
      form.gstRate === null ||
      form.purchasePrice === null ||
      form.retailPrice === null ||
      form.wholesalePrice === null ||
      form.mrp === null ||
      form.lowStockLimit === null ||
      form.warrantyMonths === null
    ) {
      this.actionError.set('Please complete all required fields');

      return;
    }

    if (form.wholesalePrice > form.retailPrice) {
      this.actionError.set('Wholesale price cannot exceed retail price');

      return;
    }

    if (form.retailPrice > form.mrp) {
      this.actionError.set('Retail price cannot exceed MRP');

      return;
    }

    const request: ProductRequest = {
      name: form.name.trim(),

      sku: form.sku.trim().toUpperCase(),

      barcode: form.barcode.trim() || null,

      modelNumber: form.modelNumber.trim() || null,

      description: form.description.trim() || null,

      categoryId: form.categoryId,

      brandId: form.brandId,

      hsnCode: form.hsnCode.trim() || null,

      gstRate: form.gstRate,

      purchasePrice: form.purchasePrice,

      retailPrice: form.retailPrice,

      wholesalePrice: form.wholesalePrice,

      mrp: form.mrp,

      unit: form.unit,

      lowStockLimit: form.lowStockLimit,

      warrantyMonths: form.warrantyMonths,
    };

    const selected = this.selectedProduct();

    if (selected) {
      this.runMutation(
        this.productService.updateProduct(selected.id, request),

        'Product updated successfully',
      );
    } else {
      this.runMutation(
        this.productService.createProduct(request),

        'Product created successfully',

        true,
      );
    }
  }

  // Activate or Deactivate

  toggleStatus(product: ProductResponse): void {
    if (this.busy() || this.showForm() || !this.canManage()) {
      return;
    }

    const action = product.active ? 'deactivate' : 'activate';

    if (!window.confirm(`Are you sure you want to ${action} "${product.name}"?`)) {
      return;
    }

    this.runMutation(
      this.productService.updateStatus(
        product.id,

        { active: !product.active },
      ),

      `Product ${action}d successfully`,
    );
  }

  // Pagination

  previousPage(): void {
    const result = this.pageData();

    if (result && !result.first && !this.busy() && !this.showForm()) {
      this.loadProducts(result.page - 1);
    }
  }

  nextPage(): void {
    const result = this.pageData();

    if (result && !result.last && !this.busy() && !this.showForm()) {
      this.loadProducts(result.page + 1);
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
    request: Observable<ProductResponse>,

    message: string,

    resetFilters: boolean = false,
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

          if (resetFilters) {
            this.resetFilters();
          }

          this.successMessage.set(message);

          this.loadProducts(resetFilters ? 0 : (this.pageData()?.page ?? 0));
        },

        error: (error) => {
          this.actionError.set(this.getErrorMessage(error, 'Unable to complete product operation'));
        },
      });
  }

  private resetEditor(): void {
    this.showForm.set(false);

    this.selectedProduct.set(null);

    this.productForm.controls.unit.enable();

    this.productForm.reset();
  }

  private clearMessages(): void {
    this.actionError.set('');

    this.successMessage.set('');
  }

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
