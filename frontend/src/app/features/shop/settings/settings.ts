import { Component, DestroyRef, OnInit, inject, signal } from '@angular/core';

import { DatePipe } from '@angular/common';

import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';

import { HttpErrorResponse } from '@angular/common/http';

import { catchError, finalize, of, switchMap, tap } from 'rxjs';

import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { ShopService } from '../services/shop.service';

import { ShopResponse, ShopUpdateRequest } from '../models/shop.model';

import { AuthService } from '../../../core/services/auth.service';

@Component({
  selector: 'app-settings',
  standalone: true,

  imports: [ReactiveFormsModule, DatePipe],

  templateUrl: './settings.html',

  styleUrl: './settings.scss',
})
export class Settings implements OnInit {
  private readonly fb = inject(FormBuilder);

  private readonly shopService = inject(ShopService);

  private readonly authService = inject(AuthService);

  private readonly destroyRef = inject(DestroyRef);

  readonly shop = signal<ShopResponse | null>(null);

  readonly loading = signal(false);

  readonly saving = signal(false);

  readonly errorMessage = signal('');

  readonly successMessage = signal('');

  readonly warningMessage = signal('');

  readonly shopForm = this.fb.nonNullable.group({
    shopName: ['', [Validators.required, Validators.maxLength(150), Validators.pattern(/\S/)]],

    ownerName: ['', [Validators.required, Validators.maxLength(100), Validators.pattern(/\S/)]],

    email: ['', [Validators.email, Validators.maxLength(150)]],

    phone: ['', [Validators.maxLength(20)]],

    gstin: ['', [Validators.pattern(/^[A-Za-z0-9]{15}$/)]],

    address: ['', [Validators.maxLength(255)]],

    city: ['', [Validators.maxLength(100)]],

    state: ['', [Validators.maxLength(100)]],

    pinCode: ['', [Validators.pattern(/^[0-9]{6}$/)]],
  });

  ngOnInit(): void {
    this.loadShop();
  }

  // Fetch current shop information

  loadShop(): void {
    if (this.loading() || this.saving()) {
      return;
    }

    this.loading.set(true);

    this.errorMessage.set('');

    this.successMessage.set('');

    this.warningMessage.set('');

    this.shopService
      .getCurrentShop()
      .pipe(
        takeUntilDestroyed(this.destroyRef),

        finalize(() => this.loading.set(false)),
      )
      .subscribe({
        next: (shop) => {
          this.applyShop(shop);
        },

        error: (error: unknown) => {
          this.errorMessage.set(this.getErrorMessage(error, 'Unable to load shop details'));
        },
      });
  }

  // Update shop information

  saveChanges(): void {
    if (this.saving() || this.loading() || !this.shop()) {
      return;
    }

    this.errorMessage.set('');

    this.successMessage.set('');

    this.warningMessage.set('');

    if (this.shopForm.invalid) {
      this.shopForm.markAllAsTouched();

      this.errorMessage.set('Please correct the highlighted fields');

      return;
    }

    if (!this.shopForm.dirty) {
      return;
    }

    this.saving.set(true);

    const form = this.shopForm.getRawValue();

    const request: ShopUpdateRequest = {
      shopName: form.shopName.trim(),

      ownerName: form.ownerName.trim(),

      email: form.email.trim().toLowerCase(),

      phone: form.phone.trim(),

      gstin: form.gstin.trim().toUpperCase(),

      address: form.address.trim(),

      city: form.city.trim(),

      state: form.state.trim(),

      pinCode: form.pinCode.trim(),
    };

    this.shopService
      .updateCurrentShop(request)
      .pipe(
        tap((updatedShop) => {
          this.applyShop(updatedShop);

          this.successMessage.set('Shop details updated successfully');
        }),

        // Refresh header and dashboard user information

        switchMap(() =>
          this.authService.getCurrentUser().pipe(
            catchError(() => {
              this.warningMessage.set('Shop saved, but account header could not be refreshed');

              return of(null);
            }),
          ),
        ),

        takeUntilDestroyed(this.destroyRef),

        finalize(() => this.saving.set(false)),
      )
      .subscribe({
        error: (error: unknown) => {
          this.errorMessage.set(this.getErrorMessage(error, 'Unable to update shop details'));
        },
      });
  }

  // Reset form to last saved information

  resetForm(): void {
    if (this.saving()) {
      return;
    }

    const currentShop = this.shop();

    if (!currentShop) {
      return;
    }

    this.applyShop(currentShop);

    this.errorMessage.set('');

    this.successMessage.set('');

    this.warningMessage.set('');
  }

  // Populate form with backend data

  private applyShop(shop: ShopResponse): void {
    this.shop.set(shop);

    this.shopForm.reset({
      shopName: shop.shopName,

      ownerName: shop.ownerName ?? '',

      email: shop.email ?? '',

      phone: shop.phone ?? '',

      gstin: shop.gstin ?? '',

      address: shop.address ?? '',

      city: shop.city ?? '',

      state: shop.state ?? '',

      pinCode: shop.pinCode ?? '',
    });
  }

  // Handle API errors

  private getErrorMessage(error: unknown, fallback: string): string {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 0) {
        return 'Unable to connect to backend';
      }

      if (error.status === 403) {
        return 'You do not have permission to manage shop settings';
      }

      if (typeof error.error?.message === 'string') {
        return error.error.message;
      }
    }

    return fallback;
  }
}
