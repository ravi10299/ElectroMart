import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatDialog } from '@angular/material/dialog';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth';
import { CatalogApi, CatalogProblem } from './catalog-api.service';
import { CatalogList } from './catalog-list';
import { boundedSearch } from './catalog-validation';
import { Product } from './catalog.models';
import { CatalogShellComponent } from './catalog-shell.component';
import { ProductEditorComponent } from './product-editor.component';
import { EditorResult } from './master-editor.component';
import { DeactivateDialogComponent } from './deactivate-dialog.component';
import { ProductDetailsComponent } from './product-details.component';

@Component({
  selector: 'em-products',
  imports: [CatalogShellComponent, RouterLink, ReactiveFormsModule, MatButtonModule, MatFormFieldModule,
    MatInputModule, MatSelectModule, MatProgressSpinnerModule],
  templateUrl: './products.component.html',
  styleUrl: './catalog-page.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ProductsComponent {
  private readonly api = inject(CatalogApi);
  private readonly dialogs = inject(MatDialog);
  readonly auth = inject(AuthService);
  readonly canRead = computed(() => this.auth.user()?.permissions.includes('products:read') ?? false);
  readonly canWrite = computed(() => this.auth.user()?.permissions.includes('products:write') ?? false);
  readonly cashier = computed(() => this.auth.user()?.role === 'CASHIER');
  readonly list = new CatalogList<Product>(query => this.api.list('products', query));
  readonly filters = inject(NonNullableFormBuilder).group({ search: [''], status: [this.cashier() ? 'active' : 'all'] });
  readonly busy = signal(false);
  readonly notice = signal('');
  readonly actionError = signal('');
  private activeDialog: { close: () => void } | undefined;
  private destroyed = false;

  constructor() {
    inject(DestroyRef).onDestroy(() => { this.destroyed = true; this.list.destroy(); this.activeDialog?.close(); });
    if (this.canRead()) this.load();
  }

  load(page = 0): void {
    if (!this.canRead()) return;
    const value = this.filters.getRawValue();
    this.list.load({ page, search: boundedSearch(value.search),
      active: this.cashier() ? true : value.status === 'all' ? undefined : value.status === 'active' });
  }

  async view(record: Product): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true);
    this.actionError.set('');
    try {
      const latest = await firstValueFrom(this.api.get('products', record.id));
      if (this.destroyed) return;
      const dialog = this.dialogs.open(ProductDetailsComponent,
        { data: latest, width: '600px', maxWidth: 'calc(100vw - 24px)' });
      this.activeDialog = dialog;
      await firstValueFrom(dialog.afterClosed());
    } catch (error: unknown) { if (!this.destroyed) this.report(error); }
    finally { this.busy.set(false); this.activeDialog = undefined; }
  }

  async edit(record: Product | null = null): Promise<void> {
    if (!this.canWrite() || this.busy()) return;
    this.busy.set(true);
    this.actionError.set('');
    this.notice.set('');
    try {
      const latest = record ? await firstValueFrom(this.api.get('products', record.id)) : null;
      if (this.destroyed) return;
      if (latest && !latest.active) { this.actionError.set('This product is inactive and cannot be edited.'); this.load(this.list.page()); return; }
      const dialog = this.dialogs.open<ProductEditorComponent, { record: Product | null }, EditorResult>(ProductEditorComponent,
        { data: { record: latest }, width: '780px', maxWidth: 'calc(100vw - 24px)', disableClose: true });
      this.activeDialog = dialog;
      const result = await firstValueFrom(dialog.afterClosed());
      if (this.destroyed) return;
      if (result?.changed || result?.checkResult) {
        if (!record && result.changed) this.filters.setValue({ search: '', status: 'all' });
        this.load(record ? this.list.page() : 0);
        this.notice.set(result.changed ? 'Product saved.' : 'Check the current products before trying the action again.');
      }
    } catch (error: unknown) { if (!this.destroyed) this.report(error); }
    finally { this.busy.set(false); this.activeDialog = undefined; }
  }

  async deactivate(record: Product): Promise<void> {
    if (!this.canWrite() || this.busy() || !record.active) return;
    this.busy.set(true);
    this.actionError.set('');
    this.notice.set('');
    try {
      const dialog = this.dialogs.open(DeactivateDialogComponent,
        { data: { name: record.name, master: false }, width: '480px', maxWidth: 'calc(100vw - 24px)' });
      this.activeDialog = dialog;
      const confirmed = await firstValueFrom(dialog.afterClosed());
      if (!confirmed || this.destroyed) return;
      await firstValueFrom(this.api.deactivate('products', record.id, record.version));
      if (!this.destroyed) { this.notice.set('Product deactivated.'); this.load(this.list.page()); }
    } catch (error: unknown) { if (!this.destroyed) this.report(error); }
    finally { this.busy.set(false); this.activeDialog = undefined; }
  }

  private report(error: unknown): void {
    this.actionError.set(error instanceof CatalogProblem ? error.message : 'The request could not be completed.');
  }
}
