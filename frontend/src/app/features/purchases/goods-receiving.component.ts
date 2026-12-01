import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { Subscription, firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth';
import { CatalogApi, CatalogProblem } from '../catalog/catalog-api.service';
import { CatalogShellComponent } from '../catalog/catalog-shell.component';
import { Product } from '../catalog/catalog.models';
import { todayLocal } from '../catalog/catalog-validation';
import { SupplierApi, SupplierProblem } from '../suppliers/supplier-api.service';
import { Supplier } from '../suppliers/supplier.models';
import { PurchaseApi, PurchaseProblem } from './purchase-api.service';
import { GoodsReceipt, GoodsReceiptInput, GoodsReceiptSummary, GOODS_COST, goodsQuantity } from './purchase.models';

interface DraftLine {
  readonly product: Product;
  readonly quantity: FormControl<string>;
  readonly unitCost: FormControl<string>;
}

@Component({
  selector: 'em-goods-receiving',
  imports: [CatalogShellComponent, RouterLink, DatePipe, ReactiveFormsModule, MatButtonModule,
    MatCheckboxModule, MatFormFieldModule, MatInputModule, MatProgressSpinnerModule],
  templateUrl: './goods-receiving.component.html',
  styleUrl: './goods-receiving.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GoodsReceivingComponent {
  private readonly api=inject(PurchaseApi);
  private readonly suppliers=inject(SupplierApi);
  private readonly catalog=inject(CatalogApi);
  private readonly auth=inject(AuthService);
  private readonly destroy=inject(DestroyRef);
  readonly canPost=computed(()=>{
    const user=this.auth.user();
    return !!user && (user.role==='ADMIN'||user.role==='MANAGER')
      && user.permissions.includes('purchases:post') && user.permissions.includes('costs:read');
  });
  readonly supplierSearch=new FormControl('',{nonNullable:true});
  readonly productSearch=new FormControl('',{nonNullable:true});
  readonly receiptSearch=new FormControl('',{nonNullable:true});
  readonly reference=new FormControl('',{nonNullable:true});
  readonly documentDate=new FormControl(todayLocal(),{nonNullable:true});
  readonly confirmed=new FormControl(false,{nonNullable:true});
  readonly chosenSupplier=signal<Supplier|null>(null);
  readonly supplierMatches=signal<readonly Supplier[]>([]);
  readonly supplierLoading=signal(false);
  readonly supplierError=signal('');
  readonly products=signal<readonly Product[]>([]);
  readonly productLoading=signal(false);
  readonly productError=signal('');
  readonly lines=signal<readonly DraftLine[]>([]);
  readonly list=signal<readonly GoodsReceiptSummary[]>([]);
  readonly page=signal(0);
  readonly total=signal(0);
  readonly listLoading=signal(false);
  readonly listLoaded=signal(false);
  readonly listError=signal('');
  readonly receipt=signal<GoodsReceipt|null>(null);
  readonly detailLoading=signal(false);
  readonly detailError=signal('');
  readonly busy=signal(false);
  readonly error=signal('');
  readonly notice=signal('');
  readonly pendingReview=signal(false);
  readonly canReview=computed(()=>this.pendingReview()&&this.listLoaded()&&!this.listLoading()&&!this.listError());
  readonly hasNext=computed(()=>(this.page()+1)*20<this.total());
  private supplierGeneration=0;
  private productGeneration=0;
  private detailGeneration=0;
  private listGeneration=0;
  private request?:Subscription;
  private destroyed=false;

  constructor(){
    this.destroy.onDestroy(()=>{
      this.destroyed=true;this.request?.unsubscribe();
      this.supplierGeneration++;this.productGeneration++;this.detailGeneration++;this.listGeneration++;
    });
    this.loadSuppliers();
    this.loadProducts();
    this.loadList();
  }

  async loadSuppliers():Promise<void> {
    const search=this.supplierSearch.value.trim();
    if(Array.from(search).length>100){this.supplierError.set('Search is limited to 100 characters.');return;}
    const gen=++this.supplierGeneration;
    this.supplierLoading.set(true);this.supplierError.set('');this.supplierMatches.set([]);
    try{
      const data=await firstValueFrom(this.suppliers.list(0,search,true));
      if(this.destroyed||gen!==this.supplierGeneration)return;
      this.supplierMatches.set(data.items);
    }catch(e:unknown){
      if(!this.destroyed&&gen===this.supplierGeneration)this.supplierError.set(this.message(e));
    }finally{if(!this.destroyed&&gen===this.supplierGeneration)this.supplierLoading.set(false);}
  }
  chooseSupplier(supplier:Supplier):void {
    if(this.busy()||this.pendingReview()||!supplier.active)return;
    this.chosenSupplier.set(supplier);
  }
  async loadProducts():Promise<void> {
    const search=this.productSearch.value.trim();
    if(Array.from(search).length>100){this.productError.set('Search is limited to 100 characters.');return;}
    const gen=++this.productGeneration;
    this.productLoading.set(true);this.productError.set('');this.products.set([]);
    try{
      const data=await firstValueFrom(this.catalog.list('products',{page:0,size:20,search,active:true}));
      if(this.destroyed||gen!==this.productGeneration)return;
      this.products.set(data.items.filter(product=>product.active));
    }catch(e:unknown){
      if(!this.destroyed&&gen===this.productGeneration)this.productError.set(this.message(e));
    }finally{if(!this.destroyed&&gen===this.productGeneration)this.productLoading.set(false);}
  }
  addProduct(product:Product):void {
    if(this.busy()||this.pendingReview()||!product.active||this.lines().length>=50
      ||this.lines().some(row=>row.product.id===product.id))return;
    this.lines.update(rows=>[...rows,{
      product,quantity:new FormControl('1',{nonNullable:true}),
      unitCost:new FormControl('',{nonNullable:true}),
    }]);
    this.error.set('');
  }
  removeProduct(id:string):void {
    if(this.busy()||this.pendingReview())return;
    this.lines.update(rows=>rows.filter(row=>row.product.id!==id));
  }
  async post():Promise<void> {
    if(this.busy()||this.pendingReview()||!this.canPost())return;
    const supplier=this.chosenSupplier(), reference=this.reference.value.trim(), date=this.documentDate.value;
    const entries=this.lines();
    if(!supplier?.active) {this.error.set('Select an active supplier first.');return;}
    if(!reference||Array.from(reference).length>100||/[\p{Cc}\uD800-\uDFFF]/u.test(reference)){
      this.error.set('Enter a valid supplier document reference (1–100 characters).');return;
    }
    if(!/^\d{4}-\d{2}-\d{2}$/.test(date)||date<'2000-01-01'
      ||!Number.isFinite(Date.parse(date))||new Date(date+'T00:00:00Z').toISOString().slice(0,10)!==date){
      this.error.set('Enter a valid document date.');return;
    }
    if(!entries.length||entries.length>50){this.error.set('Add 1–50 products before receiving goods.');return;}
    if(entries.some(row=>!goodsQuantity(row.quantity.value,row.product.fractional)
      ||!GOODS_COST.test(row.unitCost.value))){
      this.error.set('Each product needs a positive base-unit quantity and a valid nonnegative per-unit reference cost.');return;
    }
    if(!this.confirmed.value){this.error.set('Confirm that the goods have physically arrived.');return;}
    const input:GoodsReceiptInput={
      supplierId:supplier.id,documentReference:reference,documentDate:date,
      items:entries.map(row=>({
        productId:row.product.id,quantity:row.quantity.value,unitCost:row.unitCost.value,
      })),
    };
    this.busy.set(true);this.error.set('');this.notice.set('');
    let posted=false;
    try{
      const result=await firstValueFrom(this.api.post(crypto.randomUUID(),input));
      if(this.destroyed)return;
      this.receipt.set(result);this.lines.set([]);this.reference.setValue('');this.confirmed.setValue(false);
      this.chosenSupplier.set(null);
      this.receiptSearch.setValue('');this.notice.set('Goods received. Every line increased its product stock once.');
      posted=true;
    }catch(e:unknown){
      if(this.destroyed)return;
      this.error.set(this.message(e));
      if(e instanceof PurchaseProblem&&e.uncertain) {
        this.pendingReview.set(true);
        this.receiptSearch.setValue(reference);
      }
    }finally{
      this.busy.set(false);
      if(!this.destroyed&&(posted||this.pendingReview()))this.loadList(0);
    }
  }
  loadList(page=0):void {
    if(this.busy())return;
    const search=this.receiptSearch.value.trim();
    if(Array.from(search).length>100){this.listError.set('Search is limited to 100 characters.');return;}
    this.request?.unsubscribe();
    const gen=++this.listGeneration;
    this.listLoaded.set(false);this.listLoading.set(true);this.listError.set('');this.list.set([]);
    this.request=this.api.list(page,search).subscribe({
      next:data=>{
        if(this.destroyed||gen!==this.listGeneration)return;
        this.list.set(data.items);this.total.set(data.totalElements);this.page.set(data.page);
        this.listLoading.set(false);this.listLoaded.set(true);
      },
      error:(reason:unknown)=>{
        if(this.destroyed||gen!==this.listGeneration)return;
        this.listLoading.set(false);this.listError.set(this.message(reason));
      },
    });
  }
  async view(row:GoodsReceiptSummary):Promise<void> {
    if(this.detailLoading()||this.busy())return;
    const gen=++this.detailGeneration;
    this.detailLoading.set(true);this.detailError.set('');
    try{
      const detail=await firstValueFrom(this.api.get(row.id));
      if(this.destroyed||gen!==this.detailGeneration)return;
      this.receipt.set(detail);
    }catch(e:unknown){
      if(!this.destroyed&&gen===this.detailGeneration)this.detailError.set(this.message(e));
    }finally{if(!this.destroyed&&gen===this.detailGeneration)this.detailLoading.set(false);}
  }
  acknowledge():void {
    if(!this.canReview())return;
    this.pendingReview.set(false);this.error.set('');
    this.notice.set('Receipt list reviewed. Check the supplier reference before posting a new receipt.');
    this.confirmed.setValue(false);
  }
  private message(e:unknown):string {
    if(e instanceof SupplierProblem||e instanceof CatalogProblem||e instanceof PurchaseProblem)return e.message;
    return 'The request could not be completed. Check the connection.';
  }
}
