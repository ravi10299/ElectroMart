import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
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
import { MASTER_LABELS, MasterKind, MasterRecord, TaxRate, Unit, masterName } from './catalog.models';
import { CatalogShellComponent } from './catalog-shell.component';
import { EditorResult, MasterEditorComponent } from './master-editor.component';
import { DeactivateDialogComponent } from './deactivate-dialog.component';

@Component({
  selector: 'em-masters',
  imports: [CatalogShellComponent, ReactiveFormsModule, MatButtonModule, MatFormFieldModule,
    MatInputModule, MatSelectModule, MatProgressSpinnerModule],
  templateUrl: './masters.component.html',
  styleUrl: './catalog-page.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MastersComponent {
  private readonly api = inject(CatalogApi);
  private readonly dialogs = inject(MatDialog);
  readonly auth = inject(AuthService);
  readonly kind = inject(ActivatedRoute).snapshot.data['kind'] as MasterKind;
  readonly label = MASTER_LABELS[this.kind];
  readonly canRead = computed(() => this.auth.user()?.permissions.includes(`${this.kind}:read`) ?? false);
  readonly canWrite = computed(() => this.auth.user()?.permissions.includes(`${this.kind}:write`) ?? false);
  readonly cashier = computed(() => this.auth.user()?.role === 'CASHIER');
  readonly list = new CatalogList<MasterRecord>(query => this.api.list(this.kind, query));
  readonly busy = signal(false);
  readonly notice = signal('');
  readonly actionError = signal('');
  readonly filters = inject(NonNullableFormBuilder).group({ search: [''], status: [this.cashier() ? 'active' : 'all'] });
  readonly nameFor = masterName;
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
  unit(record: MasterRecord): Unit { return record as Unit; }
  tax(record: MasterRecord): TaxRate { return record as TaxRate; }

  async edit(record: MasterRecord | null = null): Promise<void> {
    if (!this.canWrite() || this.busy()) return;
    this.actionError.set('');
    this.notice.set('');
    this.busy.set(true);
    try {
      const latest = record ? await firstValueFrom(this.api.get(this.kind, record.id)) : null;
      if (this.destroyed) return;
      if (latest && !latest.active) { this.actionError.set('This record is inactive and cannot be edited.'); this.load(this.list.page()); return; }
      const dialog = this.dialogs.open<MasterEditorComponent, { kind: MasterKind; record: MasterRecord | null }, EditorResult>(MasterEditorComponent,
        { data: { kind: this.kind, record: latest }, width: '600px', maxWidth: 'calc(100vw - 24px)', disableClose: true });
      this.activeDialog = dialog;
      const result = await firstValueFrom(dialog.afterClosed());
      if (this.destroyed) return;
      if (result?.changed || result?.checkResult) {
        if (!record && result.changed) this.filters.setValue({ search: '', status: 'all' });
        this.load(record ? this.list.page() : 0);
        this.notice.set(result.changed ? `${this.label.singular[0].toUpperCase()}${this.label.singular.slice(1)} saved.` : 'Check the current records before trying the action again.');
      }
    } catch (error: unknown) { if (!this.destroyed) this.report(error); }
    finally { this.busy.set(false); this.activeDialog = undefined; }
  }

  async deactivate(record: MasterRecord): Promise<void> {
    if (!this.canWrite() || this.busy() || !record.active) return;
    this.busy.set(true);
    this.actionError.set('');
    this.notice.set('');
    try {
      const dialog = this.dialogs.open(DeactivateDialogComponent,
        { data: { name: masterName(record), master: true }, width: '480px', maxWidth: 'calc(100vw - 24px)' });
      this.activeDialog = dialog;
      const confirmed = await firstValueFrom(dialog.afterClosed());
      if (!confirmed || this.destroyed) return;
      await firstValueFrom(this.api.deactivate(this.kind, record.id, record.version));
      if (!this.destroyed) { this.notice.set('Record deactivated.'); this.load(this.list.page()); }
    } catch (error: unknown) { if (!this.destroyed) this.report(error); }
    finally { this.busy.set(false); this.activeDialog = undefined; }
  }

  private report(error: unknown): void {
    this.actionError.set(error instanceof CatalogProblem ? error.message : 'The request could not be completed.');
  }
}
