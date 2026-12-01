import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { MatDialog } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { Subscription, firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth';
import { CatalogShellComponent } from '../catalog/catalog-shell.component';
import { SupplierApi, SupplierProblem } from './supplier-api.service';
import { Supplier, SupplierPage } from './supplier.models';
import { SupplierEditorComponent } from './supplier-editor.component';
import { SupplierDeactivateDialogComponent } from './supplier-deactivate-dialog.component';

interface EditorResult {readonly changed?:boolean;readonly checkResult?:boolean;}

@Component({
  selector:'em-suppliers',
  imports:[CatalogShellComponent,ReactiveFormsModule,MatButtonModule,
    MatFormFieldModule,MatInputModule,MatSelectModule,MatProgressSpinnerModule],
  templateUrl:'./suppliers.component.html',
  styleUrl:'../catalog/catalog-page.scss',
  changeDetection:ChangeDetectionStrategy.OnPush,
})
export class SuppliersComponent {
  private readonly api=inject(SupplierApi);
  private readonly dialogs=inject(MatDialog);
  private readonly auth=inject(AuthService);
  readonly canRead=computed(()=>this.auth.user()?.permissions.includes('suppliers:read')??false);
  readonly canWrite=computed(()=>this.auth.user()?.permissions.includes('suppliers:write')??false);
  readonly filter=inject(NonNullableFormBuilder).group({search:'',status:'all'});
  readonly items=signal<readonly Supplier[]>([]);
  readonly page=signal(0);
  readonly size=20;
  readonly total=signal(0);
  readonly loading=signal(false);
  readonly error=signal('');
  readonly notice=signal('');
  readonly actionError=signal('');
  readonly busy=signal(false);
  readonly first=computed(()=>this.items().length?this.page()*this.size+1:0);
  readonly last=computed(()=>this.page()*this.size+this.items().length);
  readonly hasNext=computed(()=>this.page()<10000&&(this.page()+1)*this.size<this.total());
  private pending?:Subscription;
  private generation=0;
  private destroyed=false;
  private dialogRef?:{close:()=>void};

  constructor() {
    inject(DestroyRef).onDestroy(()=>{
      this.destroyed=true;this.generation++;this.pending?.unsubscribe();this.dialogRef?.close();
    });
    if(this.canRead())this.load();
  }

  load(page=0):void {
    if(!this.canRead())return;
    const params=this.filter.getRawValue();
    const search=params.search.trim();
    if(search.length>100){this.error.set('Search must be 100 characters or fewer.');return;}
    this.pending?.unsubscribe();
    const gen=++this.generation;
    this.loading.set(true);this.error.set('');this.items.set([]);this.page.set(page);
    this.pending=this.api.list({page,size:this.size,search,
      active:params.status==='all'?undefined:params.status==='active'}).subscribe({
      next:(result:SupplierPage)=>{
        if(this.destroyed||gen!==this.generation)return;
        this.items.set(result.items);
        this.page.set(result.page);this.total.set(result.totalElements);
        this.loading.set(false);
      },
      error:(error:unknown)=>{
        if(this.destroyed||gen!==this.generation)return;
        this.loading.set(false);this.error.set(this.message(error));
      },
    });
  }

  async edit(record:Supplier|null=null):Promise<void> {
    if(!this.canWrite()||this.busy())return;
    this.busy.set(true);this.actionError.set('');this.notice.set('');
    try {
      const current=record?await firstValueFrom(this.api.get(record.id)):null;
      if(this.destroyed)return;
      if(current&&!current.active) {
        this.actionError.set('This supplier is inactive. It cannot be edited.');
        this.load(this.page());return;
      }
      const dialog=this.dialogs.open<SupplierEditorComponent,Supplier|null,EditorResult>(
        SupplierEditorComponent,{data:current,width:'660px',maxWidth:'calc(100vw - 24px)',disableClose:true});
      this.dialogRef=dialog;
      const result=await firstValueFrom(dialog.afterClosed());
      if(this.destroyed)return;
      if(result?.changed||result?.checkResult){
        if(!record&&result.changed)this.filter.setValue({search:'',status:'all'});
        this.load(result.changed&&!record?0:this.page());
        this.notice.set(result.changed?'Supplier saved.':
          'Check the supplier list for the latest saved result before another change.');
      }
    }catch(e:unknown){if(!this.destroyed)this.actionError.set(this.message(e));}
    finally {this.busy.set(false);this.dialogRef=undefined;}
  }

  async deactivate(record:Supplier):Promise<void> {
    if(!this.canWrite()||this.busy()||!record.active)return;
    this.busy.set(true);this.actionError.set('');this.notice.set('');
    try {
      const current=await firstValueFrom(this.api.get(record.id));
      if(this.destroyed)return;
      if(!current.active){this.load(this.page());return;}
      const dialog=this.dialogs.open(SupplierDeactivateDialogComponent,{
        data:{name:current.name},width:'480px',maxWidth:'calc(100vw - 24px)'});
      this.dialogRef=dialog;
      const confirm=await firstValueFrom(dialog.afterClosed());
      if(!confirm||this.destroyed)return;
      await firstValueFrom(this.api.deactivate(current.id,current.version));
      if(this.destroyed)return;
      this.notice.set('Supplier deactivated. Existing record retained.');
      this.load(this.page());
    }catch(e:unknown){
      if(this.destroyed)return;
      const p=e instanceof SupplierProblem?e:null;
      this.actionError.set(p?.uncertain?
        'Deactivation result is unconfirmed. Refresh and inspect the latest supplier status before trying again.':
        this.message(e));
      this.load(this.page());
    }finally {this.busy.set(false);this.dialogRef=undefined;}
  }

  private message(error:unknown):string {
    return error instanceof SupplierProblem?error.message:'The supplier request could not be completed.';
  }
}
