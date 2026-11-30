import { ChangeDetectionStrategy, Component, DestroyRef, forwardRef, inject, input, signal } from '@angular/core';
import { AbstractControl, ControlValueAccessor, NG_VALIDATORS, NG_VALUE_ACCESSOR, ValidationErrors, Validator } from '@angular/forms';
import { MatAutocompleteModule, MatAutocompleteSelectedEvent } from '@angular/material/autocomplete';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subject, catchError, debounceTime, of, switchMap } from 'rxjs';
import { CatalogApi, CatalogProblem } from './catalog-api.service';
import { MasterKind, ReferenceChoice, referenceLabel } from './catalog.models';
import { boundedSearch } from './catalog-validation';

@Component({
  selector: 'em-reference-picker',
  imports: [MatAutocompleteModule, MatFormFieldModule, MatInputModule],
  providers: [
    { provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => ReferencePickerComponent), multi: true },
    { provide: NG_VALIDATORS, useExisting: forwardRef(() => ReferencePickerComponent), multi: true },
  ],
  template: `
    <mat-form-field appearance="outline" subscriptSizing="dynamic">
      <mat-label>{{ label() }}</mat-label>
      <input matInput [value]="text()" [disabled]="disabled()" [required]="required()" autocomplete="off" maxlength="100"
        [matAutocomplete]="choicesPanel" [attr.aria-invalid]="invalid()" [attr.aria-describedby]="invalid() ? errorId : null"
        (input)="typed($event)" (focus)="opened()" (blur)="touched()" />
      <mat-autocomplete #choicesPanel="matAutocomplete" [displayWith]="display" (optionSelected)="selected($event)">
        @if (loading()) { <mat-option disabled>Loading choices…</mat-option> }
        @for (choice of choices(); track choice.id) { <mat-option [value]="choice">{{ choice.label }}</mat-option> }
        @if (!loading() && !choices().length) { <mat-option disabled>{{ error() || 'No active matches. Try another search.' }}</mat-option> }
        @if (!loading() && total() > choices().length) { <mat-option disabled>{{ total() }} matches. Keep typing to narrow the choices.</mat-option> }
      </mat-autocomplete>
      @if (!disabled()) { <mat-hint>Type a name or code, then select a match.</mat-hint> }
    </mat-form-field>
    @if (invalid()) { <p class="picker-error" [id]="errorId">Select {{ label().toLowerCase() }} from the choices.</p> }
  `,
  styles: `:host{display:block;margin-bottom:20px}mat-form-field{width:100%}.picker-error{font-size:11px;color:#973e37;margin:5px 0 0;line-height:1.5}`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ReferencePickerComponent implements ControlValueAccessor, Validator {
  private static sequence = 0;
  readonly errorId = `catalog-reference-${++ReferencePickerComponent.sequence}`;
  readonly kind = input.required<MasterKind>();
  readonly label = input.required<string>();
  readonly required = input(false);
  readonly invalid = input(false);
  readonly text = signal('');
  readonly disabled = signal(false);
  readonly loading = signal(false);
  readonly choices = signal<readonly ReferenceChoice[]>([]);
  readonly total = signal(0);
  readonly error = signal('');
  private readonly api = inject(CatalogApi);
  private readonly searches = new Subject<string>();
  private choice: ReferenceChoice | null = null;
  private onChange: (value: ReferenceChoice | null) => void = () => undefined;
  private onTouched: () => void = () => undefined;
  private onValidatorChange: () => void = () => undefined;
  readonly display = (value: ReferenceChoice | string | null): string => typeof value === 'string' ? value : value?.label ?? '';

  constructor() {
    this.searches.pipe(debounceTime(180), switchMap(search => {
      this.loading.set(true);
      this.error.set('');
      this.choices.set([]);
      return this.api.list(this.kind(), { search: boundedSearch(search), active: true, size: 20 }).pipe(
        catchError(error => {
          this.error.set(error instanceof CatalogProblem ? error.message : 'Could not load choices. Try again.');
          return of(null);
        }),
      );
    }), takeUntilDestroyed(inject(DestroyRef))).subscribe(page => {
      this.loading.set(false);
      this.total.set(page?.totalElements ?? 0);
      this.choices.set(page?.items.map(record => ({ id: record.id, label: referenceLabel(this.kind(), record) })) ?? []);
    });
  }

  writeValue(value: ReferenceChoice | null): void { this.choice = value; this.text.set(value?.label ?? ''); }
  registerOnChange(callback: (value: ReferenceChoice | null) => void): void { this.onChange = callback; }
  registerOnTouched(callback: () => void): void { this.onTouched = callback; }
  registerOnValidatorChange(callback: () => void): void { this.onValidatorChange = callback; }
  validate(_control: AbstractControl): ValidationErrors | null { return this.text().trim() && !this.choice ? { reference: true } : null; }
  setDisabledState(disabled: boolean): void { this.disabled.set(disabled); }
  touched(): void { this.onTouched(); }
  opened(): void { if (!this.disabled()) this.searches.next(this.choice ? '' : this.text()); }
  typed(event: Event): void {
    const value = (event.target as HTMLInputElement).value;
    this.text.set(value);
    this.choice = null;
    this.onChange(null);
    this.onValidatorChange();
    this.searches.next(value);
  }
  selected(event: MatAutocompleteSelectedEvent): void {
    const value = event.option.value as ReferenceChoice;
    this.choice = value;
    this.text.set(value.label);
    this.onChange(value);
    this.onValidatorChange();
    this.onTouched();
  }
}
