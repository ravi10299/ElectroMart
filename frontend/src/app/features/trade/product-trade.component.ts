import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatDialog } from '@angular/material/dialog';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subscription, distinctUntilChanged, firstValueFrom, map } from 'rxjs';
import { AuthService } from '../../core/auth';
import { CatalogShellComponent } from '../catalog/catalog-shell.component';
import { TradeApi, TradeProblem } from './trade-api.service';
import { BarcodeRecord, PriceRevision, SellingDetails, TradeEditorResult, taxBasisLabel } from './trade.models';
import { TradeList } from './trade-list';
import { isDecimalId } from './trade-validation';
import { PriceEditorComponent } from './price-editor.component';
import { BarcodeEditorComponent } from './barcode-editor.component';
import { BarcodeDeactivateComponent } from './barcode-deactivate.component';

@Component({
  selector: 'em-product-trade',
  imports: [CatalogShellComponent, RouterLink, DatePipe, ReactiveFormsModule, MatButtonModule,
    MatFormFieldModule, MatSelectModule, MatProgressSpinnerModule],
  templateUrl: './product-trade.component.html',
  styleUrl: './trade-page.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ProductTradeComponent {
  private readonly api = inject(TradeApi);
  private readonly auth = inject(AuthService);
  private readonly dialogs = inject(MatDialog);
  readonly details = signal<SellingDetails | null>(null);
  readonly loading = signal(false);
  readonly error = signal('');
  readonly actionError = signal('');
  readonly notice = signal('');
  readonly busy = signal(false);
  readonly pendingReview = signal<'prices' | 'barcodes' | null>(null);
  readonly canWrite = computed(() => {
    const user = this.auth.user();
    return !!user && (user.role === 'ADMIN' || user.role === 'MANAGER') && user.permissions.includes('products:write');
  });
  readonly cashier = computed(() => this.auth.user()?.role === 'CASHIER');
  readonly barcodes = new TradeList<BarcodeRecord>();
  readonly history = new TradeList<PriceRevision>();
  readonly recoveryReady = computed(() => !!this.details() && !this.loading() && !this.error()
    && (this.pendingReview() === 'barcodes' ? this.barcodes.loaded() && !this.barcodes.loading() && !this.barcodes.error()
      : this.pendingReview() === 'prices' && this.history.loaded() && !this.history.loading() && !this.history.error()));
  readonly barcodeStatus = new FormControl('all', { nonNullable: true });
  readonly taxBasisLabel = taxBasisLabel;
  private productId = '';
  private generation = 0;
  private editorOperation = 0;
  private detailsRequest?: Subscription;
  private activeDialog?: { close: () => void };
  private destroyed = false;

  constructor() {
    const destroy = inject(DestroyRef);
    destroy.onDestroy(() => {
      this.destroyed = true;
      this.generation++;
      this.editorOperation++;
      this.detailsRequest?.unsubscribe();
      this.barcodes.clear();
      this.history.clear();
      this.activeDialog?.close();
    });
    inject(ActivatedRoute).paramMap.pipe(map(params => params.get('id') ?? ''), distinctUntilChanged(),
      takeUntilDestroyed(destroy)).subscribe(id => {
      this.editorOperation++;
      this.activeDialog?.close();
      this.activeDialog = undefined;
      this.busy.set(false);
      this.productId = id;
      this.notice.set('');
      this.actionError.set('');
      this.pendingReview.set(null);
      this.barcodeStatus.enable({ emitEvent: false });
      this.barcodeStatus.setValue('all');
      this.load();
    });
  }

  load(): void {
    const generation = ++this.generation;
    this.detailsRequest?.unsubscribe();
    this.barcodes.clear();
    this.history.clear();
    this.details.set(null);
    this.error.set('');
    if (!isDecimalId(this.productId)) { this.loading.set(false); this.error.set('This product link is not valid. Open a product from the catalogue.'); return; }
    this.loading.set(true);
    this.detailsRequest = this.api.details(this.productId).subscribe({
      next: details => {
        if (generation !== this.generation || this.destroyed) return;
        this.details.set(details);
        this.loading.set(false);
        this.loadBarcodes();
        if (this.canWrite()) this.loadHistory();
      },
      error: (error: unknown) => {
        if (generation !== this.generation || this.destroyed) return;
        this.error.set(this.message(error));
        this.loading.set(false);
      },
    });
  }

  loadBarcodes(page = 0): void {
    if (!this.details()) return;
    const active = this.cashier() ? true : this.pendingReview() === 'barcodes' || this.barcodeStatus.value === 'all' ? undefined : this.barcodeStatus.value === 'active';
    this.barcodes.load(this.api.barcodes(this.productId, page, this.barcodes.size, active));
  }

  loadHistory(page = 0): void {
    if (this.canWrite() && this.details()) this.history.load(this.api.history(this.productId, page, this.history.size));
  }

  async editPrices(): Promise<void> { await this.openEditor('prices'); }
  async assignBarcode(): Promise<void> { await this.openEditor('barcode'); }
  async deactivateBarcode(barcode: BarcodeRecord): Promise<void> { if (barcode.active) await this.openEditor('deactivate', barcode); }

  confirmReview(): void {
    if (!this.pendingReview() || !this.recoveryReady()) return;
    this.pendingReview.set(null);
    this.barcodeStatus.enable({ emitEvent: false });
    this.notice.set('Latest saved results reviewed. You can make another change when needed.');
  }

  private async openEditor(kind: 'prices' | 'barcode' | 'deactivate', barcode?: BarcodeRecord): Promise<void> {
    if (this.busy() || this.pendingReview() || !this.canWrite() || !this.details()) return;
    const generation = this.generation;
    const operation = ++this.editorOperation;
    this.busy.set(true);
    this.actionError.set('');
    this.notice.set('');
    try {
      const details = await firstValueFrom(this.api.details(this.productId));
      if (this.destroyed || generation !== this.generation) return;
      this.details.set(details);
      if (kind !== 'deactivate' && !details.product.active) { this.actionError.set('This product is inactive. Prices and new barcodes cannot be changed.'); return; }
      const config = { width: '620px', maxWidth: 'calc(100vw - 24px)', disableClose: true };
      const dialog = kind === 'prices'
        ? this.dialogs.open<PriceEditorComponent, SellingDetails, TradeEditorResult>(PriceEditorComponent, { ...config, data: details })
        : kind === 'barcode'
          ? this.dialogs.open<BarcodeEditorComponent, SellingDetails, TradeEditorResult>(BarcodeEditorComponent, { ...config, data: details })
          : this.dialogs.open<BarcodeDeactivateComponent, { details: SellingDetails; barcode: BarcodeRecord }, TradeEditorResult>(BarcodeDeactivateComponent,
            { ...config, data: { details, barcode: barcode! } });
      this.activeDialog = dialog;
      const result = await firstValueFrom(dialog.afterClosed());
      if (this.destroyed || generation !== this.generation) return;
      if (result?.changed || result?.checkResult) {
        if (result.checkResult) {
          this.pendingReview.set(kind === 'prices' ? 'prices' : 'barcodes');
          if (kind !== 'prices') {
            this.barcodeStatus.setValue('all');
            this.barcodeStatus.disable({ emitEvent: false });
          }
        }
        this.notice.set(result.changed ? kind === 'prices' ? 'Selling prices saved. A new revision was added to history.'
          : kind === 'barcode' ? 'Barcode assigned.' : 'Barcode deactivated.'
          : 'Check the latest prices and barcode list before trying the action again.');
        this.load();
      }
    } catch (error: unknown) {
      if (!this.destroyed && generation === this.generation) this.actionError.set(this.message(error));
    } finally {
      if (!this.destroyed && operation === this.editorOperation) { this.busy.set(false); this.activeDialog = undefined; }
    }
  }

  private message(error: unknown): string {
    return error instanceof TradeProblem ? error.message : 'The request could not be completed. Try again.';
  }
}
