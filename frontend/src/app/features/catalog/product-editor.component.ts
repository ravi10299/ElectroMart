import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { AbstractControl, NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { firstValueFrom } from 'rxjs';
import { CatalogApi, CatalogProblem } from './catalog-api.service';
import { Product, ProductInput, ReferenceChoice } from './catalog.models';
import { EditorResult } from './master-editor.component';
import { nonblank } from './catalog-validation';
import { ReferencePickerComponent } from './reference-picker.component';

@Component({
  selector: 'em-product-editor',
  imports: [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule,
    MatProgressSpinnerModule, ReferencePickerComponent],
  templateUrl: './product-editor.component.html',
  styleUrl: './editor-dialog.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ProductEditorComponent {
  private readonly data = inject<{ record: Product | null }>(MAT_DIALOG_DATA);
  private readonly dialog = inject(MatDialogRef<ProductEditorComponent, EditorResult>);
  private readonly api = inject(CatalogApi);
  private readonly fb = inject(NonNullableFormBuilder);
  readonly record = signal(this.data.record);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly conflict = signal(false);
  readonly uncertain = signal(false);
  readonly form = this.fb.group({
    sku: ['', [Validators.required, Validators.pattern(/^[A-Za-z0-9][A-Za-z0-9._/-]{0,79}$/)]],
    name: ['', [nonblank, Validators.maxLength(200)]],
    category: this.fb.control<ReferenceChoice | null>(null, Validators.required),
    brand: this.fb.control<ReferenceChoice | null>(null),
    baseUnit: this.fb.control<ReferenceChoice | null>(null, Validators.required),
    taxRate: this.fb.control<ReferenceChoice | null>(null, Validators.required),
    hsn: ['', Validators.pattern(/^[0-9]{0,20}$/)],
    warrantyMonths: [0, [Validators.required, Validators.min(0), Validators.max(1200),
      (control: AbstractControl<number>) => Number.isInteger(control.value) ? null : { integer: true }]],
  });

  constructor() { if (this.record()) this.applyRecord(this.record()!); }

  close(): void { if (!this.busy()) this.dialog.close({ checkResult: this.uncertain() }); }

  async reload(): Promise<void> {
    const record = this.record();
    if (!record || this.busy()) return;
    this.busy.set(true);
    try {
      const latest = await firstValueFrom(this.api.get('products', record.id));
      this.record.set(latest);
      this.applyRecord(latest);
      this.conflict.set(false);
      this.error.set(latest.active ? '' : 'This product is now inactive and cannot be edited.');
    } catch (error: unknown) { this.report(error); }
    finally { this.busy.set(false); }
  }

  async save(): Promise<void> {
    if (this.busy() || this.conflict() || this.uncertain() || this.record()?.active === false) return;
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    const values = this.form.getRawValue();
    if (!values.category || !values.baseUnit || !values.taxRate) return;
    const input: ProductInput = {
      sku: values.sku.trim().toUpperCase(), name: values.name.trim(), categoryId: values.category.id,
      brandId: values.brand?.id ?? null, baseUnitId: values.baseUnit.id, taxRateId: values.taxRate.id,
      hsn: values.hsn, warrantyMonths: values.warrantyMonths,
    };
    this.busy.set(true);
    this.error.set('');
    try {
      const record = this.record();
      if (record) await firstValueFrom(this.api.update('products', record.id, record.version, input));
      else await firstValueFrom(this.api.create('products', input));
      this.dialog.close({ changed: true });
    } catch (error: unknown) { this.report(error); }
    finally { this.busy.set(false); }
  }

  private applyRecord(record: Product): void {
    this.form.reset({
      sku: record.sku, name: record.name,
      category: { id: record.categoryId, label: record.categoryName },
      brand: record.brandId && record.brandName ? { id: record.brandId, label: record.brandName } : null,
      baseUnit: { id: record.baseUnitId, label: `${record.baseUnitName} (${record.baseUnitCode})` },
      taxRate: { id: record.taxRateId, label: `${record.taxRateCode} · ${record.taxRate}%` },
      hsn: record.hsn, warrantyMonths: record.warrantyMonths,
    });
    this.form.controls.baseUnit.disable();
    if (!record.active) this.form.disable();
  }

  private report(error: unknown): void {
    const problem = error instanceof CatalogProblem ? error : new CatalogProblem('REQUEST_FAILED', 'The request could not be completed.');
    this.error.set(problem.message);
    this.conflict.set(problem.code === 'VERSION_CONFLICT' || problem.code === 'PRECONDITION_REQUIRED');
    this.uncertain.set(problem.uncertain);
  }
}
