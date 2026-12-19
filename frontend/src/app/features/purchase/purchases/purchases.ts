import { Component, DestroyRef, OnInit, inject, signal } from '@angular/core';

import { CurrencyPipe, DatePipe } from '@angular/common';

import {
  FormArray,
  FormBuilder,
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  Validators,
} from '@angular/forms';

import { HttpErrorResponse } from '@angular/common/http';

import { finalize } from 'rxjs';

import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { PageResponse } from '../../../shared/models/page-response.model';

import { ProductResponse, ProductUnit } from '../../product/models/product.model';

import { ProductService } from '../../product/services/product.service';

import { SupplierResponse } from '../../supplier/models/supplier.model';

import { SupplierService } from '../../supplier/services/supplier.service';

import {
  PurchasePreview,
  PurchaseRequest,
  PurchaseResponse,
  PurchaseSummary,
} from '../models/purchase.model';

import { PurchaseService } from '../services/purchase.service';

interface LineControls {
  productId: FormControl<number>;

  productName: FormControl<string>;

  sku: FormControl<string>;

  unit: FormControl<ProductUnit>;

  quantity: FormControl<number | null>;

  unitPrice: FormControl<number | null>;

  discountAmount: FormControl<number | null>;

  gstRate: FormControl<number | null>;
}

type LineGroup = FormGroup<LineControls>;

@Component({
  selector: 'app-purchases',

  standalone: true,

  imports: [ReactiveFormsModule, CurrencyPipe, DatePipe],

  templateUrl: './purchases.html',

  styleUrl: './purchases.scss',
})
export class Purchases implements OnInit {
  private readonly fb = inject(FormBuilder);

  private readonly purchaseService = inject(PurchaseService);

  private readonly supplierService = inject(SupplierService);

  private readonly productService = inject(ProductService);

  private readonly destroyRef = inject(DestroyRef);

  readonly pageData = signal<PageResponse<PurchaseSummary> | null>(null);

  readonly supplierPage = signal<PageResponse<SupplierResponse> | null>(null);

  readonly productPage = signal<PageResponse<ProductResponse> | null>(null);

  readonly selectedSupplier = signal<SupplierResponse | null>(null);

  readonly invoice = signal<PurchaseResponse | null>(null);

  readonly showForm = signal(false);

  readonly loading = signal(false);

  readonly saving = signal(false);

  readonly detailLoading = signal(false);

  readonly supplierLoading = signal(false);

  readonly productLoading = signal(false);

  readonly listError = signal('');

  readonly actionError = signal('');

  readonly supplierError = signal('');

  readonly productError = signal('');

  readonly successMessage = signal('');

  private appliedSearch = '';

  private supplierKeyword = '';

  private productKeyword = '';

  readonly today = new Date(Date.now() + 330 * 60 * 1000).toISOString().slice(0, 10);

  readonly searchControl = this.fb.nonNullable.control('', Validators.maxLength(150));

  readonly supplierSearch = this.fb.nonNullable.control('', Validators.maxLength(150));

  readonly productSearch = this.fb.nonNullable.control('', Validators.maxLength(150));

  readonly items = new FormArray<LineGroup>(
    [],

    [Validators.required, Validators.maxLength(100)],
  );

  readonly form = this.fb.nonNullable.group({
    invoiceNumber: ['', [Validators.required, Validators.maxLength(80), Validators.pattern(/\S/)]],

    purchaseDate: [this.today, Validators.required],

    paidAmount: this.fb.control<number | null>(0, [
      Validators.required,
      Validators.min(0),
      Validators.pattern(/^\d{1,12}(\.\d{1,2})?$/),
    ]),

    notes: ['', Validators.maxLength(500)],

    items: this.items,
  });

  ngOnInit(): void {
    this.loadPurchases();
  }

  // Load Purchase History

  loadPurchases(page = 0): void {
    if (this.loading()) {
      return;
    }

    this.loading.set(true);

    this.listError.set('');

    this.purchaseService

      .getPurchases(page, 10, this.appliedSearch)

      .pipe(
        takeUntilDestroyed(this.destroyRef),

        finalize(() => this.loading.set(false)),
      )

      .subscribe({
        next: (response) => this.pageData.set(response),

        error: (error) => {
          this.pageData.set(null);

          this.listError.set(this.getErrorMessage(error));
        },
      });
  }

  searchPurchases(): void {
    if (this.loading() || this.saving() || this.showForm() || this.searchControl.invalid) {
      return;
    }

    this.appliedSearch = this.searchControl.value.trim();

    this.loadPurchases(0);
  }

  clearSearch(): void {
    if (this.loading() || this.showForm()) {
      return;
    }

    this.searchControl.reset();

    this.appliedSearch = '';

    this.loadPurchases(0);
  }

  // Open Purchase Form

  openCreate(): void {
    if (
      this.showForm() ||
      this.saving() ||
      this.loading() ||
      this.detailLoading() ||
      this.supplierLoading() ||
      this.productLoading()
    ) {
      return;
    }

    this.resetForm();

    this.invoice.set(null);

    this.actionError.set('');

    this.successMessage.set('');

    this.showForm.set(true);

    this.loadSuppliers(0, '');

    this.loadProducts(0, '');
  }

  // Load Active Suppliers

  loadSuppliers(page = 0, keyword = this.supplierKeyword): void {
    if (this.supplierLoading() || this.saving() || !this.showForm()) {
      return;
    }

    this.supplierKeyword = keyword.trim();

    this.supplierLoading.set(true);

    this.supplierError.set('');

    this.supplierService

      .getSuppliers(page, 10, {
        search: this.supplierKeyword,
        active: true,
      })

      .pipe(
        takeUntilDestroyed(this.destroyRef),

        finalize(() => this.supplierLoading.set(false)),
      )

      .subscribe({
        next: (response) => this.supplierPage.set(response),

        error: (error) => {
          this.supplierPage.set(null);

          this.supplierError.set(this.getErrorMessage(error));
        },
      });
  }

  searchSuppliers(): void {
    if (!this.supplierSearch.invalid) {
      this.loadSuppliers(0, this.supplierSearch.value);
    }
  }

  selectSupplier(supplier: SupplierResponse): void {
    if (this.saving() || !supplier.active) {
      return;
    }

    this.selectedSupplier.set(supplier);

    this.actionError.set('');
  }

  // Load Active Products

  loadProducts(page = 0, keyword = this.productKeyword): void {
    if (this.productLoading() || this.saving() || !this.showForm()) {
      return;
    }

    this.productKeyword = keyword.trim();

    this.productLoading.set(true);

    this.productError.set('');

    this.productService

      .getProducts(page, 10, {
        search: this.productKeyword,
        categoryId: null,
        brandId: null,
        active: true,
      })

      .pipe(
        takeUntilDestroyed(this.destroyRef),

        finalize(() => this.productLoading.set(false)),
      )

      .subscribe({
        next: (response) => this.productPage.set(response),

        error: (error) => {
          this.productPage.set(null);

          this.productError.set(this.getErrorMessage(error));
        },
      });
  }

  searchProducts(): void {
    if (!this.productSearch.invalid) {
      this.loadProducts(0, this.productSearch.value);
    }
  }

  // Add Product To FormArray

  addProduct(product: ProductResponse): void {
    if (this.saving() || !product.active || !this.showForm()) {
      return;
    }

    this.actionError.set('');

    if (this.items.length >= 100) {
      this.actionError.set('Maximum 100 products allowed');

      return;
    }

    const alreadyExists = this.items.controls.some(
      (row) => row.controls.productId.value === product.id,
    );

    if (alreadyExists) {
      this.actionError.set('Product is already in the invoice. Update its quantity.');

      return;
    }

    const quantityPattern =
      product.unit === 'METER' || product.unit === 'KG' ? /^\d{1,9}(\.\d{1,3})?$/ : /^\d{1,9}$/;

    const row: LineGroup = this.fb.group({
      productId: this.fb.nonNullable.control(product.id),

      productName: this.fb.nonNullable.control(product.name),

      sku: this.fb.nonNullable.control(product.sku),

      unit: this.fb.nonNullable.control(product.unit),

      quantity: this.fb.control<number | null>(1, [
        Validators.required,
        Validators.min(0.001),
        Validators.pattern(quantityPattern),
      ]),

      unitPrice: this.fb.control<number | null>(product.purchasePrice, [
        Validators.required,
        Validators.min(0),
        Validators.pattern(/^\d{1,10}(\.\d{1,2})?$/),
      ]),

      discountAmount: this.fb.control<number | null>(0, [
        Validators.required,
        Validators.min(0),
        Validators.pattern(/^\d{1,12}(\.\d{1,2})?$/),
      ]),

      gstRate: this.fb.control<number | null>(product.gstRate, [
        Validators.required,
        Validators.min(0),
        Validators.max(100),
        Validators.pattern(/^\d{1,3}(\.\d{1,2})?$/),
      ]),
    });

    this.items.push(row);
  }

  removeProduct(index: number): void {
    if (this.saving()) {
      return;
    }

    this.items.removeAt(index);
  }

  // Calculate Exact Decimal Preview Using Scaled Integers

  preview(): PurchasePreview | null {
    if (this.items.length === 0 || this.items.invalid || this.form.controls.paidAmount.invalid) {
      return null;
    }

    const maxCents = 99999999999999n;

    let subtotal = 0n;

    let discount = 0n;

    let tax = 0n;

    for (const row of this.items.getRawValue()) {
      const quantity = this.scaled(row.quantity, 3);

      const price = this.scaled(row.unitPrice, 2);

      const lineDiscount = this.scaled(row.discountAmount, 2);

      const gst = this.scaled(row.gstRate, 2);

      if (quantity === null || price === null || lineDiscount === null || gst === null) {
        return null;
      }

      const gross = this.roundDivide(quantity * price, 1000n);

      if (lineDiscount > gross) {
        return null;
      }

      const taxable = gross - lineDiscount;

      const lineTax = this.roundDivide(taxable * gst, 10000n);

      subtotal += gross;

      discount += lineDiscount;

      tax += lineTax;
    }

    const taxable = subtotal - discount;

    const total = taxable + tax;

    const paid = this.scaled(this.form.controls.paidAmount.value, 2);

    if (paid === null || paid > total || subtotal > maxCents || total > maxCents) {
      return null;
    }

    const amount = (cents: bigint) => Number(cents) / 100;

    return {
      subtotal: amount(subtotal),

      discountAmount: amount(discount),

      taxableAmount: amount(taxable),

      taxAmount: amount(tax),

      grandTotal: amount(total),

      paidAmount: amount(paid),

      dueAmount: amount(total - paid),
    };
  }

  private scaled(value: number | null, places: number): bigint | null {
    if (value === null || !Number.isFinite(value) || value < 0) {
      return null;
    }

    const text = String(value);

    if (!/^\d+(\.\d+)?$/.test(text)) {
      return null;
    }

    const [whole, fraction = ''] = text.split('.');

    if (fraction.length > places) {
      return null;
    }

    return BigInt(whole + fraction.padEnd(places, '0'));
  }

  private roundDivide(value: bigint, divisor: bigint): bigint {
    return (value + divisor / 2n) / divisor;
  }

  // Save Purchase Invoice

  savePurchase(): void {
    if (this.saving() || !this.showForm() || this.supplierLoading() || this.productLoading()) {
      return;
    }

    this.actionError.set('');

    const supplier = this.selectedSupplier();

    if (!supplier) {
      this.actionError.set('Please select a supplier');

      return;
    }

    if (this.form.invalid) {
      this.form.markAllAsTouched();

      this.actionError.set('Please complete all required fields');

      return;
    }

    const totals = this.preview();

    if (!totals || totals.grandTotal <= 0) {
      this.actionError.set('Check quantities, discounts, paid amount and invoice total');

      return;
    }

    const value = this.form.getRawValue();

    if (value.purchaseDate > this.today) {
      this.actionError.set('Purchase date cannot be in the future');

      return;
    }

    const request: PurchaseRequest = {
      supplierId: supplier.id,

      invoiceNumber: value.invoiceNumber.trim(),

      purchaseDate: value.purchaseDate,

      paidAmount: value.paidAmount!,

      notes: value.notes.trim() || null,

      items: value.items.map((item) => ({
        productId: item.productId,

        quantity: item.quantity!,

        unitPrice: item.unitPrice!,

        discountAmount: item.discountAmount!,

        gstRate: item.gstRate!,
      })),
    };

    if (
      !window.confirm(
        'Confirm purchase? Stock will increase and the posted invoice cannot be edited.',
      )
    ) {
      return;
    }

    this.saving.set(true);

    this.purchaseService

      .createPurchase(request)

      .pipe(
        takeUntilDestroyed(this.destroyRef),

        finalize(() => this.saving.set(false)),
      )

      .subscribe({
        next: (response) => {
          this.resetForm();

          this.showForm.set(false);

          this.invoice.set(response);

          this.successMessage.set('Purchase saved and inventory updated successfully');

          this.searchControl.reset();

          this.appliedSearch = '';

          this.loadPurchases(0);
        },

        error: (error) => {
          this.actionError.set(this.getErrorMessage(error));
        },
      });
  }

  // View Complete Invoice

  viewPurchase(id: number): void {
    if (this.detailLoading() || this.showForm() || this.saving()) {
      return;
    }

    this.detailLoading.set(true);

    this.actionError.set('');

    this.invoice.set(null);

    this.purchaseService

      .getPurchase(id)

      .pipe(
        takeUntilDestroyed(this.destroyRef),

        finalize(() => this.detailLoading.set(false)),
      )

      .subscribe({
        next: (response) => this.invoice.set(response),

        error: (error) => {
          this.actionError.set(this.getErrorMessage(error));
        },
      });
  }

  closeInvoice(): void {
    this.invoice.set(null);
  }

  closeForm(): void {
    if (this.saving() || this.productLoading() || this.supplierLoading()) {
      return;
    }

    this.resetForm();

    this.showForm.set(false);

    this.actionError.set('');
  }

  private resetForm(): void {
    this.items.clear();

    this.form.reset({
      invoiceNumber: '',

      purchaseDate: this.today,

      paidAmount: 0,

      notes: '',
    });

    this.selectedSupplier.set(null);

    this.supplierPage.set(null);

    this.productPage.set(null);

    this.supplierSearch.reset();

    this.productSearch.reset();

    this.supplierError.set('');

    this.productError.set('');

    this.supplierKeyword = '';

    this.productKeyword = '';
  }

  private getErrorMessage(error: unknown): string {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 0) {
        return 'Connection failed. Check purchase history before retrying.';
      }

      if (error.status === 403) {
        return 'You do not have permission for this operation';
      }

      if (typeof error.error?.message === 'string') {
        return error.error.message;
      }
    }

    return 'Unable to complete the operation. Check purchase history before retrying.';
  }
}
