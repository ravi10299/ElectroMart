import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { FormControl, NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { Subscription, firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth';
import { CatalogShellComponent } from '../catalog/catalog-shell.component';
import { SupplierApi, SupplierProblem } from './supplier-api.service';
import { Supplier, SupplierInput, validSupplier } from './supplier.models';

@Component({
  selector: 'em-suppliers',
  imports: [CatalogShellComponent, RouterLink, ReactiveFormsModule, MatButtonModule, MatFormFieldModule,
    MatInputModule, MatSelectModule, MatProgressSpinnerModule],
  templateUrl: './suppliers.component.html',
  styleUrl: './suppliers.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SuppliersComponent {
  private readonly api=inject(SupplierApi);
  private readonly auth=inject(AuthService);
  private readonly destroy=inject(DestroyRef);
  private readonly fb=inject(NonNullableFormBuilder);
  readonly canWrite=computed(()=>{
    const user=this.auth.user();
    return !!user && (user.role==='ADMIN'||user.role==='MANAGER')
      && user.permissions.includes('suppliers:write');
  });
  readonly search=new FormControl('',{nonNullable:true});
  readonly status=new FormControl('all',{nonNullable:true});
  readonly form=this.fb.group({name:'',phone:'',gstin:'',address:''});
  readonly rows=signal<readonly Supplier[]>([]);
  readonly page=signal(0);
  readonly total=signal(0);
  readonly loading=signal(false);
  readonly loaded=signal(false);
  readonly error=signal('');
  readonly notice=signal('');
  readonly actionError=signal('');
  readonly busy=signal(false);
  readonly editorOpen=signal(false);
  readonly editing=signal<Supplier|null>(null);
  readonly conflict=signal(false);
  readonly pendingReview=signal(false);
  readonly confirmDeactivate=signal<string|null>(null);
  readonly hasNext=computed(()=>(this.page()+1)*20<this.total());
  private subscription?:Subscription;
  private generation=0;
  private destroyed=false;

  constructor(){
    this.destroy.onDestroy(()=>{this.destroyed=true;this.generation++;this.subscription?.unsubscribe();});
    this.load();
  }
  load(page=0):void {
    if(this.busy())return;
    const search=this.search.value.trim();
    if(Array.from(search).length>100){this.error.set('Search is limited to 100 characters.');return;}
    const active=this.status.value==='all'?undefined:this.status.value==='active';
    this.subscription?.unsubscribe();
    const gen=++this.generation;
    this.error.set('');this.loading.set(true);this.loaded.set(false);
    this.rows.set([]);
    this.subscription=this.api.list(page,search,active).subscribe({
      next:data=>{
        if(this.destroyed||gen!==this.generation)return;
        this.rows.set(data.items);this.page.set(data.page);this.total.set(data.totalElements);
        this.loading.set(false);this.loaded.set(true);
      },
      error:(reason:unknown)=>{
        if(this.destroyed||gen!==this.generation)return;
        this.loading.set(false);this.error.set(this.message(reason));
      },
    });
  }
  add():void {
    if(!this.canWrite()||this.busy()||this.pendingReview())return;
    this.editing.set(null);
    this.form.setValue({name:'',phone:'',gstin:'',address:''});
    this.editorOpen.set(true);this.conflict.set(false);this.actionError.set('');this.confirmDeactivate.set(null);
  }
  edit(row:Supplier):void {
    if(!this.canWrite()||!row.active||this.busy()||this.pendingReview())return;
    this.editing.set(row);
    this.apply(row);
    this.editorOpen.set(true);this.conflict.set(false);this.actionError.set('');this.confirmDeactivate.set(null);
  }
  close():void {
    if(this.busy()||this.pendingReview())return;
    this.editorOpen.set(false);this.conflict.set(false);this.actionError.set('');
  }
  async reloadEditor():Promise<void> {
    const row=this.editing();
    if(!row||this.busy())return;
    this.busy.set(true);this.actionError.set('');
    try {
      const current=await firstValueFrom(this.api.get(row.id));
      if(this.destroyed)return;
      this.editing.set(current);this.apply(current);
      this.conflict.set(false);
      if(!current.active)this.actionError.set('This supplier is inactive.');
    } catch(e:unknown) {if(!this.destroyed)this.actionError.set(this.message(e));}
    finally {this.busy.set(false);}
  }
  async save():Promise<void> {
    if(!this.canWrite()||!this.editorOpen()||this.busy()||this.conflict()||this.pendingReview())return;
    const v=this.form.getRawValue();
    const input:SupplierInput={
      name:v.name.trim(),phone:v.phone.trim()||null,
      gstin:v.gstin.trim().toUpperCase()||null,address:v.address.trim()||null,
    };
    if(!validSupplier(input)){
      this.actionError.set('Enter a supplier name and correct phone, GSTIN format or address.');return;
    }
    this.busy.set(true);this.actionError.set('');this.notice.set('');
    let saved=false;
    try{
      const row=this.editing();
      if(row)await firstValueFrom(this.api.update(row.id,row.version,input));
      else await firstValueFrom(this.api.create(input));
      if(this.destroyed)return;
      this.editorOpen.set(false);this.editing.set(null);saved=true;
      this.notice.set(row?'Supplier updated.':'Supplier added.');
    }catch(e:unknown){
      if(!this.destroyed){
        this.actionError.set(this.message(e));
        if(e instanceof SupplierProblem&&e.code==='VERSION_CONFLICT')this.conflict.set(true);
        if(e instanceof SupplierProblem&&e.uncertain)this.pendingReview.set(true);
      }
    }finally{
      this.busy.set(false);
      if(saved&&!this.destroyed){this.search.setValue('');this.status.setValue('all');this.load(0);}
      else if(this.pendingReview()&&!this.destroyed)this.load(0);
    }
  }
  requestDeactivate(row:Supplier):void {
    if(!this.canWrite()||!row.active||this.busy()||this.pendingReview())return;
    this.confirmDeactivate.set(row.id);
  }
  async deactivate(row:Supplier):Promise<void> {
    if(!this.canWrite()||this.confirmDeactivate()!==row.id||this.busy()||this.pendingReview())return;
    this.busy.set(true);this.actionError.set('');this.confirmDeactivate.set(null);
    let success=false;
    try{
      await firstValueFrom(this.api.deactivate(row.id,row.version));
      if(this.destroyed)return;
      this.notice.set('Supplier deactivated. Existing goods receipts remain unchanged.');success=true;
    }catch(e:unknown){
      if(!this.destroyed){
        this.actionError.set(this.message(e));
        if(e instanceof SupplierProblem&&e.uncertain)this.pendingReview.set(true);
      }
    }finally{
      this.busy.set(false);
      if(!this.destroyed&&(success||this.pendingReview()))this.load(this.page());
    }
  }
  acknowledge():void {
    if(!this.pendingReview()||this.loading()||!this.loaded()||this.error())return;
    this.pendingReview.set(false);this.editorOpen.set(false);this.editing.set(null);
    this.conflict.set(false);this.actionError.set('');
    this.notice.set('List reviewed. Check a supplier record before making another change.');
  }
  private apply(row:Supplier):void {
    this.form.setValue({name:row.name,phone:row.phone??'',gstin:row.gstin??'',address:row.address??''});
  }
  private message(e:unknown):string {
    return e instanceof SupplierProblem?e.message:'Supplier request could not be completed.';
  }
}
