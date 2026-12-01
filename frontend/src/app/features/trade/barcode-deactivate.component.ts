import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth';
import { TradeApi, TradeProblem } from './trade-api.service';
import { BarcodeRecord, SellingDetails, TradeEditorResult } from './trade.models';
import { reason } from './trade-validation';

@Component({
  selector: 'em-barcode-deactivate',
  imports: [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatProgressSpinnerModule],
  styleUrl: './trade-editor.scss',
  template: `
    <div class="editor-heading">
      <h2 mat-dialog-title>Deactivate barcode</h2>
      <button mat-button class="close-button" aria-label="Close deactivation form" [disabled]="busy()" (click)="close()">×</button>
    </div>
    <form [formGroup]="form" (ngSubmit)="save()">
      <mat-dialog-content class="editor-content">
        <div class="product-context"><strong class="exact-code">{{ data.barcode.barcode }}</strong><span>{{ details().product.name }}</span></div>
        @if (error()) { <div class="notice notice--error" role="alert">{{ error() }}</div> }
        @if (conflict()) {
          <div class="recovery-actions"><button mat-stroked-button type="button" [disabled]="busy()" (click)="reload()">Reload latest</button>
          <p>Review the latest product before confirming this action again.</p></div>
        }
        <p class="helper">The code will stop resolving in lookup. It remains reserved for this product and cannot be reassigned or reactivated.</p>
        <mat-form-field appearance="outline"><mat-label>Reason for deactivation</mat-label>
          <input matInput formControlName="reason" autocomplete="off" maxlength="510">
          <mat-error>Enter a single-line reason of 1–255 characters.</mat-error>
        </mat-form-field>
      </mat-dialog-content>
      <mat-dialog-actions class="editor-actions">
        <button mat-button type="button" [disabled]="busy()" (click)="close()">{{ uncertain() ? 'Close and check latest' : 'Cancel' }}</button>
        <button mat-flat-button type="submit" [disabled]="busy() || conflict() || uncertain() || !canWrite()">
          @if (busy()) { <mat-spinner diameter="17" /> } Deactivate barcode
        </button>
      </mat-dialog-actions>
    </form>`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BarcodeDeactivateComponent {
  readonly data = inject<{ details: SellingDetails; barcode: BarcodeRecord }>(MAT_DIALOG_DATA);
  private readonly dialog = inject(MatDialogRef<BarcodeDeactivateComponent, TradeEditorResult>);
  private readonly api = inject(TradeApi);
  private readonly auth = inject(AuthService);
  readonly details = signal(this.data.details);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly conflict = signal(false);
  readonly uncertain = signal(false);
  readonly canWrite = computed(() => {
    const user = this.auth.user();
    return !!user && (user.role === 'ADMIN' || user.role === 'MANAGER') && user.permissions.includes('products:write');
  });
  readonly form = inject(NonNullableFormBuilder).group({ reason: ['', reason] });
  private destroyed = false;

  constructor() { inject(DestroyRef).onDestroy(() => { this.destroyed = true; }); }

  close(): void { if (!this.busy()) this.dialog.close({ checkResult: this.uncertain() }); }

  async reload(): Promise<void> {
    if (this.busy() || this.uncertain()) return;
    this.busy.set(true);
    try {
      const details = await firstValueFrom(this.api.details(this.details().product.id));
      if (!this.destroyed) { this.details.set(details); this.conflict.set(false); this.error.set(''); }
    } catch (error: unknown) { if (!this.destroyed) this.report(error); }
    finally { if (!this.destroyed) this.busy.set(false); }
  }

  async save(): Promise<void> {
    if (this.busy() || this.conflict() || this.uncertain() || !this.canWrite()) return;
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    this.busy.set(true);
    this.error.set('');
    try {
      await firstValueFrom(this.api.deactivateBarcode(this.details().product.id, this.data.barcode.id, this.details().version,
        this.form.getRawValue().reason.trim()));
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
