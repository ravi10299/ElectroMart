import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { Product } from './catalog.models';

@Component({
  selector: 'em-product-details',
  imports: [MatDialogModule, MatButtonModule],
  template: `
    <h2 mat-dialog-title>{{ product.name }}</h2>
    <mat-dialog-content>
      <p class="sku">{{ product.sku }} <span>{{ product.active ? 'Active' : 'Inactive' }}</span></p>
      <dl>
        <div><dt>Category</dt><dd>{{ product.categoryName }}</dd></div>
        <div><dt>Brand</dt><dd>{{ product.brandName || 'Not assigned' }}</dd></div>
        <div><dt>Base unit</dt><dd>{{ product.baseUnitName }} ({{ product.baseUnitCode }})</dd></div>
        <div><dt>Quantities</dt><dd>{{ product.fractional ? 'Fractional allowed' : 'Whole numbers' }}</dd></div>
        <div><dt>Tax rate</dt><dd>{{ product.taxRateCode }} · {{ product.taxRate }}%</dd></div>
        <div><dt>HSN</dt><dd>{{ product.hsn || 'Not assigned' }}</dd></div>
        <div><dt>Warranty</dt><dd>{{ product.warrantyMonths ? product.warrantyMonths + ' months' : 'No warranty' }}</dd></div>
      </dl>
      <p class="scope">Use Prices &amp; barcodes on the product list to view its selling details. Stock quantities and billing are still to come.</p>
    </mat-dialog-content>
    <mat-dialog-actions align="end"><button mat-flat-button mat-dialog-close>Close details</button></mat-dialog-actions>
  `,
  styles: `h2{font-size:24px!important;overflow-wrap:anywhere}.sku{display:flex;align-items:center;gap:15px;color:#315dc9;font-size:13px;font-weight:600;overflow-wrap:anywhere}.sku span{font-size:10px;padding:5px 8px;background:#edf1f8;border-radius:5px;color:#56627b}dl{margin:24px 0}dl>div{display:flex;justify-content:space-between;align-items:baseline;gap:20px;padding:12px 0;border-bottom:1px solid #e5e7eb}dt{color:#626d80;font-size:12px}dd{color:#1b2940;font-size:13px;margin:0;text-align:right;overflow-wrap:anywhere}.scope{font-size:12px;line-height:1.7;color:#626d80}mat-dialog-actions{padding:12px 24px 20px}`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ProductDetailsComponent { readonly product = inject<Product>(MAT_DIALOG_DATA); }
