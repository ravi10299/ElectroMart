import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { Subscription } from 'rxjs';
import { CatalogShellComponent } from '../catalog/catalog-shell.component';
import { TradeApi, TradeProblem } from './trade-api.service';
import { BarcodeLookup, taxBasisLabel } from './trade.models';
import { barcode } from './trade-validation';

@Component({
  selector: 'em-barcode-lookup',
  imports: [CatalogShellComponent, RouterLink, ReactiveFormsModule, MatButtonModule, MatFormFieldModule,
    MatInputModule, MatProgressSpinnerModule],
  templateUrl: './barcode-lookup.component.html',
  styleUrl: './trade-page.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BarcodeLookupComponent {
  private readonly api = inject(TradeApi);
  readonly form = inject(NonNullableFormBuilder).group({ barcode: ['', barcode] });
  readonly result = signal<BarcodeLookup | null>(null);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly searched = signal(false);
  readonly taxBasisLabel = taxBasisLabel;
  private request?: Subscription;
  private generation = 0;

  constructor() { inject(DestroyRef).onDestroy(() => { this.generation++; this.request?.unsubscribe(); }); }

  lookup(): void {
    const generation = ++this.generation;
    this.request?.unsubscribe();
    this.result.set(null);
    this.error.set('');
    this.busy.set(false);
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    this.busy.set(true);
    this.searched.set(true);
    this.request = this.api.lookup(this.form.getRawValue().barcode).subscribe({
      next: result => {
        if (generation !== this.generation) return;
        this.result.set(result);
        this.busy.set(false);
      },
      error: (error: unknown) => {
        if (generation !== this.generation) return;
        this.error.set(error instanceof TradeProblem ? error.message : 'The barcode could not be looked up. Try again.');
        this.busy.set(false);
      },
    });
  }
}
