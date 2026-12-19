import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';

import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';

import { DatePipe } from '@angular/common';

import { HttpErrorResponse } from '@angular/common/http';

import { Observable, finalize } from 'rxjs';

import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { BrandService } from '../services/brand.service';

import { BrandResponse, BrandRequest } from '../models/brand.model';

import { PageResponse } from '../../../shared/models/page-response.model';

@Component({
  selector: 'app-brands',

  standalone: true,

  imports: [ReactiveFormsModule, DatePipe],

  templateUrl: './brands.html',

  styleUrl: './brands.scss',
})
export class Brands implements OnInit {
  private readonly fb = inject(FormBuilder);

  private readonly brandService = inject(BrandService);

  private readonly destroyRef = inject(DestroyRef);

  readonly pageData = signal<PageResponse<BrandResponse> | null>(null);

  readonly selectedBrand = signal<BrandResponse | null>(null);

  readonly showForm = signal(false);

  readonly loading = signal(false);

  readonly saving = signal(false);

  readonly busy = computed(() => this.loading() || this.saving());

  readonly errorMessage = signal('');

  readonly successMessage = signal('');

  private appliedSearch = '';

  private readonly pageSize = 10;

  // Search Form

  readonly searchForm = this.fb.nonNullable.group({
    search: ['', Validators.maxLength(100)],
  });

  // Brand Form

  readonly brandForm = this.fb.nonNullable.group({
    name: ['', [Validators.required, Validators.maxLength(100), Validators.pattern(/\S/)]],

    description: ['', Validators.maxLength(500)],
  });

  ngOnInit(): void {
    this.loadBrands();
  }

  // Load Brands

  loadBrands(page: number = 0): void {
    if (this.loading()) {
      return;
    }

    this.loading.set(true);

    this.errorMessage.set('');

    this.brandService

      .getBrands(
        page,

        this.pageSize,

        this.appliedSearch,
      )

      .pipe(
        takeUntilDestroyed(this.destroyRef),

        finalize(() => this.loading.set(false)),
      )

      .subscribe({
        next: (response) => {
          this.pageData.set(response);
        },

        error: (error) => {
          this.pageData.set(null);

          this.errorMessage.set(this.getErrorMessage(error, 'Unable to load brands'));
        },
      });
  }

  // Search Brands

  searchBrands(): void {
    if (this.busy() || this.showForm() || this.searchForm.invalid) {
      return;
    }

    this.appliedSearch = this.searchForm.controls.search.value.trim();

    this.loadBrands(0);
  }

  // Clear Search

  clearSearch(): void {
    if (this.busy() || this.showForm()) {
      return;
    }

    this.searchForm.reset();

    this.appliedSearch = '';

    this.loadBrands(0);
  }

  // Open Create Form

  openCreate(): void {
    if (this.busy() || this.showForm()) {
      return;
    }

    this.clearMessages();

    this.selectedBrand.set(null);

    this.brandForm.reset();

    this.showForm.set(true);
  }

  // Open Edit Form

  openEdit(brand: BrandResponse): void {
    if (this.busy() || this.showForm()) {
      return;
    }

    this.clearMessages();

    this.selectedBrand.set(brand);

    this.brandForm.reset({
      name: brand.name,

      description: brand.description ?? '',
    });

    this.showForm.set(true);
  }

  // Create or Update Brand

  saveBrand(): void {
    if (this.busy() || !this.showForm()) {
      return;
    }

    this.clearMessages();

    if (this.brandForm.invalid) {
      this.brandForm.markAllAsTouched();

      this.errorMessage.set('Please correct the highlighted fields');

      return;
    }

    const form = this.brandForm.getRawValue();

    const request: BrandRequest = {
      name: form.name.trim(),

      description: form.description.trim(),
    };

    const selected = this.selectedBrand();

    if (selected) {
      this.runMutation(
        this.brandService.updateBrand(selected.id, request),

        'Brand updated successfully',
      );
    } else {
      this.runMutation(
        this.brandService.createBrand(request),

        'Brand created successfully',

        0,

        true,
      );
    }
  }

  // Activate or Deactivate Brand

  toggleStatus(brand: BrandResponse): void {
    if (this.busy() || this.showForm()) {
      return;
    }

    const action = brand.active ? 'deactivate' : 'activate';

    const confirmed = window.confirm(`Are you sure you want to ${action} "${brand.name}"?`);

    if (!confirmed) {
      return;
    }

    this.runMutation(
      this.brandService.updateStatus(
        brand.id,

        { active: !brand.active },
      ),

      `Brand ${action}d successfully`,
    );
  }

  // Previous Page

  previousPage(): void {
    const result = this.pageData();

    if (result && !result.first && !this.busy() && !this.showForm()) {
      this.loadBrands(result.page - 1);
    }
  }

  // Next Page

  nextPage(): void {
    const result = this.pageData();

    if (result && !result.last && !this.busy() && !this.showForm()) {
      this.loadBrands(result.page + 1);
    }
  }

  // Close Form

  closeForm(): void {
    if (this.saving()) {
      return;
    }

    this.resetEditor();

    this.clearMessages();
  }

  // Common Mutation Handler

  private runMutation(
    request: Observable<BrandResponse>,

    message: string,

    page: number = this.pageData()?.page ?? 0,

    clearSearchOnSuccess: boolean = false,
  ): void {
    if (this.busy()) {
      return;
    }

    this.clearMessages();

    this.saving.set(true);

    request

      .pipe(
        takeUntilDestroyed(this.destroyRef),

        finalize(() => this.saving.set(false)),
      )

      .subscribe({
        next: () => {
          this.resetEditor();

          if (clearSearchOnSuccess) {
            this.searchForm.reset();

            this.appliedSearch = '';
          }

          this.successMessage.set(message);

          this.loadBrands(page);
        },

        error: (error) => {
          this.errorMessage.set(this.getErrorMessage(error, 'Unable to complete operation'));
        },
      });
  }

  // Reset Form State

  private resetEditor(): void {
    this.showForm.set(false);

    this.selectedBrand.set(null);

    this.brandForm.reset();
  }

  // Clear Messages

  private clearMessages(): void {
    this.errorMessage.set('');

    this.successMessage.set('');
  }

  // Handle API Errors

  private getErrorMessage(
    error: unknown,

    fallback: string,
  ): string {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 0) {
        return 'Unable to connect to backend';
      }

      if (error.status === 403) {
        return 'You do not have permission for this operation';
      }

      if (typeof error.error?.message === 'string') {
        return error.error.message;
      }
    }

    return fallback;
  }
}
