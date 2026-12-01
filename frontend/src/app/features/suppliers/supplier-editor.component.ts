import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatDialogModule, MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { firstValueFrom } from 'rxjs';
import { nonblank } from '../catalog/catalog-validation';
import { SupplierApi, SupplierProblem } from './supplier-api.service';
import { Supplier, SupplierInput, SUPPLIER_GSTIN, supplierPhoneValid } from './supplier.models';

interface EditResult { readonly changed?:boolean; readonly checkResult?:boolean; }

@Component({
  selector:'em-supplier-editor',
  imports:[ReactiveFormsModule,MatDialogModule,MatButtonModule,MatFormFieldModule,
    MatInputModule,MatProgressSpinnerModule],
  templateUrl:'./supplier-editor.component.html',
  styleUrl:'../catalog/editor-dialog.scss',
  changeDetection:ChangeDetectionStrategy.OnPush,
})
export class SupplierEditorComponent {
  readonly record=signal<Supplier|null>(inject<Supplier|null>(MAT_DIALOG_DATA));
  private readonly dialog=inject(MatDialogRef<SupplierEditorComponent,EditResult>);
  private readonly api=inject(SupplierApi);
  readonly busy=signal(false);
  readonly error=signal('');
  readonly conflict=signal(false);
  readonly uncertain=signal(false);
  readonly form=inject(NonNullableFormBuilder).group({
    name:['',[nonblank,Validators.maxLength(200)]],
    phone:['',[Validators.maxLength(30)]],
    gstin:['',[Validators.maxLength(15)]],
    address:['',[Validators.maxLength(500)]],
  });

  constructor() { this.apply(this.record()); }

  phoneValid():boolean {return supplierPhoneValid(this.form.controls.phone.value);}
  gstinValid():boolean {
    const value=this.form.controls.gstin.value.trim();
    return value===''||SUPPLIER_GSTIN.test(value);
  }
  close():void {if(!this.busy())this.dialog.close({checkResult:this.uncertain()});}
  async reload():Promise<void> {
    const row=this.record();
    if(!row||this.busy())return;
    this.busy.set(true);
    try {
      const latest=await firstValueFrom(this.api.get(row.id));
      this.record.set(latest);
      this.apply(latest);
      this.conflict.set(false);
      this.error.set(latest.active?'':'This supplier is inactive and cannot be edited.');
    } catch(e:unknown) {this.report(e);}
    finally {this.busy.set(false);}
  }
  async save():Promise<void> {
    if(this.busy()||this.conflict()||this.uncertain()||this.record()?.active===false)return;
    if(this.form.invalid||!this.phoneValid()||!this.gstinValid()) {
      this.form.markAllAsTouched();this.error.set('Correct the name, phone or GSTIN before saving.');return;
    }
    this.busy.set(true);this.error.set('');
    try {
      const row=this.record();
      const data=this.payload();
      if(row)await firstValueFrom(this.api.update(row.id,row.version,data));
      else await firstValueFrom(this.api.create(data));
      this.dialog.close({changed:true});
    } catch(e:unknown) {this.report(e);}
    finally {this.busy.set(false);}
  }
  private payload():SupplierInput {
    const value=this.form.getRawValue();
    return {
      name:value.name.trim(),
      phone:value.phone.trim()||null,
      gstin:value.gstin.trim().toUpperCase()||null,
      address:value.address.trim()||null,
    };
  }
  private apply(row:Supplier|null):void {
    if(!row)return;
    this.form.setValue({name:row.name,phone:row.phone??'',gstin:row.gstin??'',address:row.address??''});
    this.form.markAsPristine();this.form.markAsUntouched();
  }
  private report(error:unknown):void {
    const p=error instanceof SupplierProblem?error:new SupplierProblem('REQUEST_FAILED','Cannot save supplier.');
    this.error.set(p.message);
    this.conflict.set(p.code==='VERSION_CONFLICT'||p.code==='PRECONDITION_REQUIRED');
    this.uncertain.set(p.uncertain);
  }
}
