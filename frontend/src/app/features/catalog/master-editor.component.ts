import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { firstValueFrom } from 'rxjs';
import { CatalogApi, CatalogProblem } from './catalog-api.service';
import { CatalogInputs, MASTER_LABELS, MasterKind, MasterRecord, TaxRate, Unit } from './catalog.models';
import { calendarDate, dateRange, nonblank, taxRateValidator, todayLocal } from './catalog-validation';

export interface MasterEditorData { readonly kind: MasterKind; readonly record: MasterRecord | null; }
export interface EditorResult { readonly changed?: boolean; readonly checkResult?: boolean; }

@Component({
  selector: 'em-master-editor',
  imports: [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule,
    MatCheckboxModule, MatProgressSpinnerModule],
  templateUrl: './master-editor.component.html',
  styleUrl: './editor-dialog.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MasterEditorComponent {
  readonly data = inject<MasterEditorData>(MAT_DIALOG_DATA);
  private readonly dialog = inject(MatDialogRef<MasterEditorComponent, EditorResult>);
  private readonly api = inject(CatalogApi);
  private readonly fb = inject(NonNullableFormBuilder);
  readonly kind = this.data.kind;
  readonly label = MASTER_LABELS[this.kind];
  readonly record = signal(this.data.record);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly conflict = signal(false);
  readonly uncertain = signal(false);
  readonly form = this.fb.group({
    name: [''], code: [''], fractional: [false], rate: ['0.0000'],
    effectiveFrom: [todayLocal()], effectiveTo: [''],
  }, { validators: this.kind === 'tax-rates' ? dateRange : [] });

  constructor() {
    if (this.kind !== 'tax-rates') this.form.controls.name.addValidators([nonblank, Validators.maxLength(this.kind === 'units' ? 100 : 150)]);
    if (this.kind === 'units') this.form.controls.code.addValidators([Validators.required, Validators.pattern(/^[A-Za-z0-9][A-Za-z0-9._-]{0,29}$/)]);
    if (this.kind === 'tax-rates') {
      this.form.controls.code.addValidators([Validators.required, Validators.pattern(/^[A-Za-z0-9][A-Za-z0-9._-]{0,49}$/)]);
      this.form.controls.rate.addValidators([Validators.required, taxRateValidator]);
      this.form.controls.effectiveFrom.addValidators([Validators.required, calendarDate]);
      this.form.controls.effectiveTo.addValidators(calendarDate);
    }
    this.applyRecord(this.record());
    Object.values(this.form.controls).forEach(control => control.updateValueAndValidity({ emitEvent: false }));
    this.form.updateValueAndValidity({ emitEvent: false });
  }

  close(): void { if (!this.busy()) this.dialog.close({ checkResult: this.uncertain() }); }

  async reload(): Promise<void> {
    const record = this.record();
    if (!record || this.busy()) return;
    this.busy.set(true);
    try {
      const latest = await firstValueFrom(this.api.get(this.kind, record.id));
      this.record.set(latest);
      this.applyRecord(latest);
      this.conflict.set(false);
      this.error.set(latest.active ? '' : 'This record is now inactive and cannot be edited.');
    } catch (error: unknown) { this.report(error); }
    finally { this.busy.set(false); }
  }

  async save(): Promise<void> {
    if (this.busy() || this.conflict() || this.uncertain() || this.record()?.active === false) return;
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    this.busy.set(true);
    this.error.set('');
    try {
      const record = this.record();
      const input = this.payload();
      if (record) await firstValueFrom(this.api.update(this.kind, record.id, record.version, input));
      else await firstValueFrom(this.api.create(this.kind, input));
      this.dialog.close({ changed: true });
    } catch (error: unknown) { this.report(error); }
    finally { this.busy.set(false); }
  }

  private payload(): CatalogInputs[MasterKind] {
    const value = this.form.getRawValue();
    if (this.kind === 'units') return { name: value.name.trim(), code: value.code.trim().toUpperCase(), fractional: value.fractional };
    if (this.kind === 'tax-rates') return { code: value.code.trim().toUpperCase(), rate: value.rate,
      effectiveFrom: value.effectiveFrom, effectiveTo: value.effectiveTo || null };
    return { name: value.name.trim() };
  }

  private applyRecord(record: MasterRecord | null): void {
    if (!record) return;
    if ('name' in record) this.form.controls.name.setValue(record.name);
    if (this.kind === 'units') { const unit = record as Unit; this.form.patchValue({ code: unit.code, fractional: unit.fractional }); }
    if (this.kind === 'tax-rates') {
      const tax = record as TaxRate;
      this.form.patchValue({ code: tax.code, rate: tax.rate, effectiveFrom: tax.effectiveFrom, effectiveTo: tax.effectiveTo ?? '' });
    }
    this.form.markAsPristine();
    this.form.markAsUntouched();
  }

  private report(error: unknown): void {
    const problem = error instanceof CatalogProblem ? error : new CatalogProblem('REQUEST_FAILED', 'The request could not be completed.');
    this.error.set(problem.message);
    this.conflict.set(problem.code === 'VERSION_CONFLICT' || problem.code === 'PRECONDITION_REQUIRED');
    this.uncertain.set(problem.uncertain);
  }
}
