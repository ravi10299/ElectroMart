import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth';
import { TradeApi, TradeProblem } from './trade-api.service';
import { SellingDetails, TradeEditorResult } from './trade.models';
import { barcode } from './trade-validation';

@Component({
  selector: 'em-barcode-editor',
  imports: [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule,
    MatSelectModule, MatProgressSpinnerModule],
  templateUrl: './barcode-editor.component.html',
  styleUrl: './trade-editor.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BarcodeEditorComponent {
  private readonly data = inject<SellingDetails>(MAT_DIALOG_DATA);
  private readonly dialog = inject(MatDialogRef<BarcodeEditorComponent, TradeEditorResult>);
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
  readonly form = this.fb.group({ mode: this.fb.control<'MANUAL' | 'GENERATE'>('MANUAL'), barcode: ['', barcode] });
  private destroyed = false;

  constructor() {
    const destroy = inject(DestroyRef);
    destroy.onDestroy(() => { this.destroyed = true; });
    this.form.controls.mode.valueChanges.pipe(takeUntilDestroyed(destroy)).subscribe(mode => {
      if (mode === 'GENERATE') this.form.controls.barcode.disable(); else this.form.controls.barcode.enable();
    });
  }

  close(): void { if (!this.busy()) this.dialog.close({ checkResult: this.uncertain() }); }

  async reload(): Promise<void> {
    if (this.busy() || this.uncertain()) return;
    this.busy.set(true);
    try {
      const latest = await firstValueFrom(this.api.details(this.details().product.id));
      if (this.destroyed) return;
      this.details.set(latest);
      this.conflict.set(false);
      this.error.set(latest.product.active ? '' : 'This product is now inactive. New barcodes cannot be assigned.');
    } catch (error: unknown) { if (!this.destroyed) this.report(error); }
    finally { if (!this.destroyed) this.busy.set(false); }
  }

  async save(): Promise<void> {
    if (this.busy() || this.conflict() || this.uncertain() || !this.canWrite() || !this.details().product.active) return;
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    const value = this.form.getRawValue();
    this.busy.set(true);
    this.error.set('');
    try {
      await firstValueFrom(this.api.assignBarcode(this.details().product.id, this.details().version,
        { mode: value.mode, barcode: value.mode === 'GENERATE' ? null : value.barcode }));
      if (!this.destroyed) this.dialog.close({ changed: true });
    } catch (error: unknown) { if (!this.destroyed) this.report(error); }
    finally { if (!this.destroyed) this.busy.set(false); }
  }

  private report(error: unknown): void {
    const problem = error instanceof TradeProblem ? error : new TradeProblem('REQUEST_FAILED', 'The request could not be completed.');
    this.error.set(problem.message);
    this.conflict.set(problem.code === 'VERSION_CONFLICT' || problem.code === 'PRECONDITION_REQUIRED');
    this.uncertain.set(problem.uncertain);
  }
}
