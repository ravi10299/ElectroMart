import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';

@Component({
  selector: 'em-deactivate-dialog',
  imports: [MatDialogModule, MatButtonModule],
  template: `
    <h2 mat-dialog-title>Deactivate {{ data.name }}?</h2>
    <mat-dialog-content>
      <p>The record will remain in the catalogue as inactive. Inactive records cannot be edited or reactivated in this version.</p>
      @if (data.master) { <p>An active product using this record will prevent deactivation.</p> }
    </mat-dialog-content>
    <mat-dialog-actions align="end"><button mat-button [mat-dialog-close]="false">Cancel</button>
      <button mat-flat-button [mat-dialog-close]="true">Deactivate</button></mat-dialog-actions>
  `,
  styles: `h2{font-size:22px!important;overflow-wrap:anywhere}p{font-size:13px;line-height:1.8;color:#626d80}mat-dialog-actions{padding:12px 24px 20px}`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DeactivateDialogComponent {
  readonly data = inject<{ name: string; master: boolean }>(MAT_DIALOG_DATA);
}
