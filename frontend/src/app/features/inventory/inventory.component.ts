import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormControl, NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { Subscription, firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth';
import { CatalogShellComponent } from '../catalog/catalog-shell.component';
import { InventoryApi, InventoryProblem } from './inventory-api.service';
import { StockBalance, StockMovement, validStockCount } from './inventory.models';

@Component({
  selector: 'em-inventory',
  imports: [CatalogShellComponent, DatePipe, RouterLink, ReactiveFormsModule, MatButtonModule,
    MatFormFieldModule, MatInputModule, MatProgressSpinnerModule],
  templateUrl: './inventory.component.html',
  styleUrl: './inventory.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InventoryComponent {
  private readonly api = inject(InventoryApi);
  private readonly auth = inject(AuthService);
  private readonly destroy = inject(DestroyRef);
  readonly canCount = computed(() => {
    const user = this.auth.user();
    return !!user && (user.role === 'ADMIN' || user.role === 'MANAGER')
      && user.permissions.includes('inventory:adjust');
  });
  readonly search = new FormControl('', { nonNullable: true });
  readonly countForm = inject(NonNullableFormBuilder).group({ quantity: '', reason: '' });
  readonly items = signal<readonly StockBalance[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly loading = signal(false);
  readonly loaded = signal(false);
  readonly error = signal('');
  readonly notice = signal('');
  readonly actionError = signal('');
  readonly busy = signal(false);
  readonly selected = signal<StockBalance | null>(null);
  readonly history = signal<readonly StockMovement[]>([]);
  readonly historyLoading = signal(false);
  readonly historyError = signal('');
  readonly historyPage = signal(0);
  readonly historyTotal = signal(0);
  readonly pendingReview = signal(false);
  readonly reviewReady = computed(() => this.loaded() && !this.loading() && !this.error()
    && !this.historyLoading() && !this.historyError()
    && !!this.selected() && this.items().some(item => item.productId === this.selected()!.productId));
  readonly hasNext = computed(() => (this.page() + 1) * 20 < this.total());
  readonly historyNext = computed(() => (this.historyPage() + 1) * 20 < this.historyTotal());
  private listRequest?: Subscription;
  private historyRequest?: Subscription;
  private listGeneration = 0;
  private historyGeneration = 0;
  private destroyed = false;

  constructor() {
    this.destroy.onDestroy(() => {
      this.destroyed = true;
      this.listGeneration++;
      this.historyGeneration++;
      this.listRequest?.unsubscribe();
      this.historyRequest?.unsubscribe();
    });
    this.load();
  }

  load(page = 0): void {
    if (this.busy()) return;
    const search = this.search.value.trim();
    if (search.length > 100) { this.error.set('Search must be at most 100 characters.'); return; }
    this.listRequest?.unsubscribe();
    const generation = ++this.listGeneration;
    this.loading.set(true);
    this.loaded.set(false);
    this.error.set('');
    this.items.set([]);
    this.listRequest = this.api.balances(page, search).subscribe({
      next: result => {
        if (this.destroyed || generation !== this.listGeneration) return;
        this.items.set(result.items);
        this.total.set(result.totalElements);
        this.page.set(result.page);
        this.loading.set(false);
        this.loaded.set(true);
        if (this.selected()) {
          const current = result.items.find(item => item.productId === this.selected()!.productId);
          if (current) this.selected.set(current);
        }
      },
      error: (error: unknown) => {
        if (this.destroyed || generation !== this.listGeneration) return;
        this.loading.set(false);
        this.error.set(this.message(error));
      },
    });
  }

  select(row: StockBalance): void {
    if (this.busy() || this.pendingReview()) return;
    this.selected.set(row);
    this.countForm.setValue({ quantity: row.recorded ? row.quantity.replace(/\.0+$/, '') : '', reason: '' });
    this.actionError.set('');
    this.loadHistory();
  }

  close(): void {
    if (this.busy() || this.pendingReview()) return;
    this.selected.set(null);
    this.historyRequest?.unsubscribe();
    this.history.set([]);
    this.historyError.set('');
    this.historyLoading.set(false);
  }

  loadHistory(page = 0): void {
    const row = this.selected();
    if (!row) return;
    this.historyRequest?.unsubscribe();
    const generation = ++this.historyGeneration;
    this.historyLoading.set(true);
    this.historyError.set('');
    this.history.set([]);
    this.historyRequest = this.api.movements(row.productId, page).subscribe({
      next: result => {
        if (this.destroyed || generation !== this.historyGeneration) return;
        this.history.set(result.items);
        this.historyTotal.set(result.totalElements);
        this.historyPage.set(result.page);
        this.historyLoading.set(false);
      },
      error: error => {
        if (this.destroyed || generation !== this.historyGeneration) return;
        this.historyLoading.set(false);
        this.historyError.set(this.message(error));
      },
    });
  }

  async postCount(): Promise<void> {
    const row = this.selected();
    if (!this.canCount() || !row?.active || this.busy() || this.pendingReview()) return;
    const { quantity, reason } = this.countForm.getRawValue();
    if (!validStockCount(quantity, row.fractional) || !reason.trim() || reason.trim().length > 255) {
      this.actionError.set('Enter a valid nonnegative quantity in the base unit and a reason (1–255 characters).');
      return;
    }
    this.busy.set(true);
    this.actionError.set('');
    this.notice.set('');
    const key = crypto.randomUUID();
    try {
      const outcome = await firstValueFrom(this.api.postCount(row.version, key,
        { productId: row.productId, countedQuantity: quantity, reason: reason.trim() }));
      if (this.destroyed) return;
      this.notice.set(outcome.replayed ? 'This count was already recorded.' : 'Physical stock count posted. Movement history updated.');
      this.selected.set(null);
      this.search.setValue('');
      this.load(0);
    } catch (error: unknown) {
      if (this.destroyed) return;
      this.actionError.set(this.message(error));
      if (error instanceof InventoryProblem && error.uncertain) {
        this.pendingReview.set(true);
        this.search.setValue('');
      }
    } finally {
      this.busy.set(false);
      if (!this.destroyed && this.pendingReview()) {
        this.load(0);
        this.loadHistory();
      } else if (!this.destroyed && !this.selected()) this.load(0);
    }
  }

  confirmReview(): void {
    if (!this.pendingReview() || !this.reviewReady()) return;
    this.pendingReview.set(false);
    this.notice.set('The latest balance and movements have been checked. Review the current quantity before any new count.');
    this.actionError.set('');
    this.countForm.setValue({ quantity: '', reason: '' });
  }

  private message(error: unknown): string {
    return error instanceof InventoryProblem ? error.message : 'The inventory request could not be completed.';
  }
}
