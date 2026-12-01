import { Component, ChangeDetectionStrategy, inject } from '@angular/core';
import { MatDialogModule, MAT_DIALOG_DATA } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';

@Component({
  selector:'em-supplier-deactivate',
  standalone:true,
  imports:[MatDialogModule,MatButtonModule],
  template:`
    <h2 mat-dialog-title>Deactivate {{ data.name }}?</h2>
    <mat-dialog-content>
      <p>The supplier remains in history but cannot be selected for new purchase invoices once purchases are available.</p>
      <p>This version does not allow reactivation. No supplier will be deleted.</p>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" [mat-dialog-close]="false">Cancel</button>
      <button mat-flat-button type="button" [mat-dialog-close]="true">Deactivate</button>
    </mat-dialog-actions>
  `,
  styles:`h2{font-size:22px!important;overflow-wrap:anywhere}p{font-size:13px;line-height:1.8;color:#626d80}mat-dialog-actions{padding:12px 24px 20px}`,
  changeDetection:ChangeDetectionStrategy.OnPush,
})
export class SupplierDeactivateDialogComponent {
  readonly data=inject<{name:string}>(MAT_DIALOG_DATA);
}
