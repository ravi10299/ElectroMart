import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth';
import { TradeApi, TradeProblem } from './trade-api.service';
import { SellingDetails, TaxBasis, TradeEditorResult } from './trade.models';
import { money, optionalMoney, reason } from './trade-validation';

@Component({
  selector: 'em-price-editor',
  imports: [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule,
    MatSelectModule, MatProgressSpinnerModule],
  templateUrl: './price-editor.component.html',
  styleUrl: './trade-editor.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PriceEditorComponent {
  private readonly data = inject<SellingDetails>(MAT_DIALOG_DATA);
  private readonly dialog = inject(MatDialogRef<PriceEditorComponent, TradeEditorResult>);
  private readonly api = inject(TradeApi);
  private readonly auth = inject(AuthService);
  private readonly fb = inject(NonNullableFormBuilder);
  readonly details = signal(this.data);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly conflict = signal(false);
  readonly uncertain = signal(false);
  readonly canWrite = computed(() => {
    const user = this.auth.user();
    return !!user && (user.role === 'ADMIN' || user.role === 'MANAGER') && user.permissions.includes('products:write');
  });
  readonly form = this.fb.group({
    retailPrice: ['', money],
    wholesalePrice: ['', optionalMoney],
    taxBasis: this.fb.control<TaxBasis | ''>('', Validators.required),
    reason: ['', reason],
  });
  private destroyed = false;

  constructor() {
    inject(DestroyRef).onDestroy(() => { this.destroyed = true; });
    this.applyDetails(this.data);
  }

  close(): void { if (!this.busy()) this.dialog.close({ checkResult: this.uncertain() }); }

  async reload(): Promise<void> {
    if (this.busy() || this.uncertain()) return;
    this.busy.set(true);
    try {
      const latest = await firstValueFrom(this.api.details(this.details().product.id));
      if (this.destroyed) return;
      this.details.set(latest);
      this.applyDetails(latest);
      this.conflict.set(false);
      this.error.set(latest.product.active ? '' : 'This product is now inactive. Prices cannot be changed.');
    } catch (error: unknown) { if (!this.destroyed) this.report(error); }
    finally { if (!this.destroyed) this.busy.set(false); }
  }

  async save(): Promise<void> {
    if (this.busy() || this.conflict() || this.uncertain() || !this.canWrite() || !this.details().product.active) return;
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    const value = this.form.getRawValue();
    if (!value.taxBasis) return;
    this.busy.set(true);
    this.error.set('');
    try {
      await firstValueFrom(this.api.setPrices(this.details().product.id, this.details().version, {
        retailPrice: value.retailPrice, wholesalePrice: value.wholesalePrice === '' ? null : value.wholesalePrice,
        taxBasis: value.taxBasis, reason: value.reason.trim(),
      }));
      if (!this.destroyed) this.dialog.close({ changed: true });
    } catch (error: unknown) { if (!this.destroyed) this.report(error); }
    finally { if (!this.destroyed) this.busy.set(false); }
  }

  private applyDetails(details: SellingDetails): void {
    const price = details.currentPrice;
    this.form.reset({ retailPrice: price?.retailPrice ?? '', wholesalePrice: price?.wholesalePrice ?? '',
      taxBasis: price?.taxBasis ?? '', reason: '' });
    if (details.product.active) this.form.enable(); else this.form.disable();
  }

  private report(error: unknown): void {
    const problem = error instanceof TradeProblem ? error : new TradeProblem('REQUEST_FAILED', 'The request could not be completed.');
    this.error.set(problem.message);
    this.conflict.set(problem.code === 'VERSION_CONFLICT' || problem.code === 'PRECONDITION_REQUIRED');
    this.uncertain.set(problem.uncertain);
  }
}
