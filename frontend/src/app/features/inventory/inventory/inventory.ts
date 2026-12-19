import { DatePipe, DecimalPipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { finalize, forkJoin } from 'rxjs';

import { AuthService } from '../../../core/services/auth.service';
import type { PageResponse } from '../../../shared/models/page-response.model';
import type { ProductOption } from '../../product/models/product.model';
import { ProductService } from '../../product/services/product.service';
import type {
  AdjustmentType,
  InventoryFilters,
  InventoryRow,
  InventorySummary,
  StockAdjustmentRequest,
  StockMovementResponse,
} from '../models/inventory.model';
import { InventoryService } from '../services/inventory.service';

@Component({
  selector: 'app-inventory',
  standalone: true,
  imports: [ReactiveFormsModule, DecimalPipe, DatePipe],
  templateUrl: './inventory.html',
  styleUrl: './inventory.scss',
})
export class Inventory implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly auth = inject(AuthService);
  private readonly inventory = inject(InventoryService);
  private readonly products = inject(ProductService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly pageSize = 10;

  readonly pageData = signal<PageResponse<InventoryRow> | null>(null);
  readonly summary = signal<InventorySummary | null>(null);
  readonly categories = signal<ProductOption[]>([]);
  readonly selectedProduct = signal<InventoryRow | null>(null);
  readonly historyProduct = signal<InventoryRow | null>(null);
  readonly historyPage = signal<PageResponse<StockMovementResponse> | null>(null);

  readonly loading = signal(false);
  readonly optionsLoading = signal(false);
  readonly historyLoading = signal(false);
  readonly saving = signal(false);
  readonly uncertainAdjustment = signal(false);
  readonly listError = signal('');
  readonly optionsError = signal('');
  readonly historyError = signal('');
  readonly actionError = signal('');
  readonly successMessage = signal('');

  readonly busy = computed(
    () => this.loading() || this.optionsLoading() || this.historyLoading() || this.saving(),
  );

  readonly canManage = computed(() => {
    const role = this.auth.user()?.role;
    return role === 'SHOP_ADMIN' || role === 'MANAGER';
  });

  readonly filterForm = this.fb.nonNullable.group({
    search: ['', Validators.maxLength(150)],
    categoryId: this.fb.control<number | null>(null),
    status: this.fb.nonNullable.control<InventoryFilters['status']>('ALL'),
  });

  readonly adjustmentForm = this.fb.nonNullable.group({
    movementType: this.fb.nonNullable.control<AdjustmentType>('ADJUSTMENT_IN', Validators.required),
    quantity: this.fb.control<number | null>(null, [
      Validators.required,
      Validators.min(0.001),
      Validators.pattern(/^\d{1,9}(\.\d{1,3})?$/),
    ]),
    reason: ['', [Validators.required, Validators.maxLength(250), Validators.pattern(/\S/)]],
  });

  private appliedFilters: InventoryFilters = this.filterForm.getRawValue();
  private pendingRequest: StockAdjustmentRequest | null = null;

  ngOnInit(): void {
    this.loadCategories();
    this.loadInventory();
  }

  loadCategories(): void {
    if (this.optionsLoading()) return;
    this.optionsError.set('');
    this.optionsLoading.set(true);
    this.products
      .getOptions()
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.optionsLoading.set(false)),
      )
      .subscribe({
        next: (result) => this.categories.set(result.categories),
        error: (err) => this.optionsError.set(this.message(err, 'Unable to load categories.')),
      });
  }

  loadInventory(page = 0): void {
    if (page < 0 || this.loading() || this.selectedProduct()) return;
    this.listError.set('');
    this.loading.set(true);
    forkJoin({
      rows: this.inventory.getInventory(page, this.pageSize, this.appliedFilters),
      totals: this.inventory.getSummary(),
    })
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.loading.set(false)),
      )
      .subscribe({
        next: ({ rows, totals }) => {
          this.pageData.set(rows);
          this.summary.set(totals);
        },
        error: (err) => {
          this.pageData.set(null);
          this.summary.set(null);
          this.listError.set(this.message(err, 'Unable to load inventory.'));
        },
      });
  }

  searchInventory(): void {
    if (this.busy() || this.selectedProduct()) return;
    if (this.filterForm.invalid) {
      this.filterForm.markAllAsTouched();
      this.listError.set('Search must be at most 150 characters.');
      return;
    }
    const values = this.filterForm.getRawValue();
    this.appliedFilters = { ...values, search: values.search.trim() };
    this.loadInventory();
  }

  filterByStatus(status: InventoryFilters['status']): void {
    if (this.busy() || this.selectedProduct()) return;
    this.filterForm.controls.status.setValue(status);
    this.searchInventory();
  }

  clearFilters(): void {
    if (this.busy() || this.selectedProduct()) return;
    this.filterForm.reset();
    this.searchInventory();
  }

  openHistory(product: InventoryRow): void {
    if (this.busy() || this.selectedProduct()) return;
    this.historyProduct.set(product);
    this.historyPage.set(null);
    this.loadHistory();
  }

  loadHistory(page = 0): void {
    const product = this.historyProduct();
    if (!product || this.historyLoading() || page < 0) return;
    this.historyLoading.set(true);
    this.historyError.set('');
    this.inventory
      .getMovements(product.productId, page, this.pageSize)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.historyLoading.set(false)),
      )
      .subscribe({
        next: (result) => this.historyPage.set(result),
        error: (err) => {
          this.historyPage.set(null);
          this.historyError.set(this.message(err, 'Unable to load stock history.'));
        },
      });
  }

  closeHistory(): void {
    if (this.historyLoading()) return;
    this.historyProduct.set(null);
    this.historyPage.set(null);
    this.historyError.set('');
  }

  openAdjustment(product: InventoryRow): void {
    if (this.busy() || this.selectedProduct() || !this.canManage()) return;
    this.successMessage.set('');
    this.actionError.set('');
    if (!product.productActive) {
      this.actionError.set('Activate the product before adjusting stock.');
      return;
    }
    this.closeHistory();
    this.adjustmentForm.reset();
    this.selectedProduct.set(product);
  }

  closeAdjustment(): void {
    if (this.saving()) return;
    if (
      this.uncertainAdjustment() &&
      !window.confirm(
        'The adjustment may already be saved. Close and check stock history before entering it again?',
      )
    )
      return;
    this.resetAdjustment();
  }

  private resetAdjustment(): void {
    this.pendingRequest = null;
    this.uncertainAdjustment.set(false);
    this.selectedProduct.set(null);
    this.actionError.set('');
    this.adjustmentForm.reset();
  }

  saveAdjustment(): void {
    const product = this.selectedProduct();
    if (!product || !this.canManage() || this.busy() || this.uncertainAdjustment()) return;
    this.actionError.set('');
    this.adjustmentForm.markAllAsTouched();
    const { movementType, quantity, reason } = this.adjustmentForm.getRawValue();
    if (this.adjustmentForm.invalid || quantity === null) return;

    if (product.unit !== 'KG' && product.unit !== 'METER' && !Number.isInteger(quantity)) {
      this.actionError.set('Enter a whole number for this unit.');
      return;
    }
    if (movementType === 'ADJUSTMENT_OUT' && quantity > product.quantity) {
      this.actionError.set('Quantity exceeds available stock.');
      return;
    }

    this.pendingRequest = {
      productId: product.productId,
      movementType,
      quantity,
      reason: reason.trim(),
      requestId: crypto.randomUUID(),
    };
    this.sendAdjustment(this.pendingRequest);
  }

  retryAdjustment(): void {
    // Reuse the same request ID so a lost response cannot cause a second deduction.
    if (this.busy() || !this.canManage() || !this.uncertainAdjustment()) return;
    if (this.pendingRequest) this.sendAdjustment(this.pendingRequest);
  }

  private sendAdjustment(request: StockAdjustmentRequest): void {
    this.saving.set(true);
    this.actionError.set('');
    this.inventory
      .adjustStock(request)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.saving.set(false)),
      )
      .subscribe({
        next: (movement) => {
          this.resetAdjustment();
          this.successMessage.set(
            'Stock updated. Balance after adjustment: ' + movement.balanceAfter,
          );
          this.loadInventory(this.pageData()?.page ?? 0);
        },
        error: (err: unknown) => {
          const uncertain =
            this.uncertainAdjustment() ||
            !(err instanceof HttpErrorResponse) ||
            err.status === 0 ||
            err.status === 408 ||
            err.status >= 500 ||
            (err.status >= 200 && err.status < 300);
          this.uncertainAdjustment.set(uncertain);
          if (!uncertain) this.pendingRequest = null;
          this.actionError.set(
            uncertain
              ? 'Result unconfirmed. Retry the same adjustment or check stock history.'
              : this.message(err, 'Stock adjustment failed.'),
          );
        },
      });
  }

  private message(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      if (err.status === 0) return 'Unable to connect to the backend.';
      if (err.status === 403) return 'You do not have permission for this operation.';
      const detail = err.error?.message;
      if (typeof detail === 'string' && detail.trim()) return detail;
    } else if (err instanceof Error && err.message) {
      return err.message;
    }
    return fallback;
  }
}
