import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';

import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';

import { DatePipe } from '@angular/common';

import { HttpErrorResponse } from '@angular/common/http';

import { Observable, finalize } from 'rxjs';

import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { CategoryService } from '../services/category.service';

import { CategoryResponse, CategoryRequest } from '../models/category.model';

import { PageResponse } from '../../../shared/models/page-response.model';

@Component({
  selector: 'app-categories',

  standalone: true,

  imports: [ReactiveFormsModule, DatePipe],

  templateUrl: './categories.html',

  styleUrl: './categories.scss',
})
export class Categories implements OnInit {
  private readonly fb = inject(FormBuilder);

  private readonly categoryService = inject(CategoryService);

  private readonly destroyRef = inject(DestroyRef);

  readonly pageData = signal<PageResponse<CategoryResponse> | null>(null);

  readonly selectedCategory = signal<CategoryResponse | null>(null);

  readonly showForm = signal(false);

  readonly loading = signal(false);

  readonly saving = signal(false);

  readonly busy = computed(() => this.loading() || this.saving());

  readonly errorMessage = signal('');

  readonly successMessage = signal('');

  private appliedSearch = '';

  private readonly pageSize = 10;

  readonly searchForm = this.fb.nonNullable.group({
    search: ['', Validators.maxLength(100)],
  });

  readonly categoryForm = this.fb.nonNullable.group({
    name: ['', [Validators.required, Validators.maxLength(100), Validators.pattern(/\S/)]],

    description: ['', Validators.maxLength(500)],
  });

  ngOnInit(): void {
    this.loadCategories();
  }

  // Load Categories

  loadCategories(page: number = 0): void {
    if (this.loading()) {
      return;
    }

    this.loading.set(true);

    this.errorMessage.set('');

    this.categoryService

      .getCategories(page, this.pageSize, this.appliedSearch)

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

          this.errorMessage.set(this.getErrorMessage(error, 'Unable to load categories'));
        },
      });
  }

  // Search Categories

  searchCategories(): void {
    if (this.busy() || this.searchForm.invalid) {
      return;
    }

    this.appliedSearch = this.searchForm.controls.search.value.trim();

    this.loadCategories(0);
  }

  // Clear Search

  clearSearch(): void {
    if (this.busy()) {
      return;
    }

    this.searchForm.reset();

    this.appliedSearch = '';

    this.loadCategories(0);
  }

  // Open Create Form

  openCreate(): void {
    if (this.busy()) {
      return;
    }

    this.clearMessages();

    this.selectedCategory.set(null);

    this.categoryForm.reset();

    this.showForm.set(true);
  }

  // Open Edit Form

  openEdit(category: CategoryResponse): void {
    if (this.busy()) {
      return;
    }

    this.clearMessages();

    this.selectedCategory.set(category);

    this.categoryForm.reset({
      name: category.name,

      description: category.description ?? '',
    });

    this.showForm.set(true);
  }

  // Create or Update Category

  saveCategory(): void {
    if (this.busy() || !this.showForm()) {
      return;
    }

    this.clearMessages();

    if (this.categoryForm.invalid) {
      this.categoryForm.markAllAsTouched();

      this.errorMessage.set('Please correct the highlighted fields');

      return;
    }

    const form = this.categoryForm.getRawValue();

    const request: CategoryRequest = {
      name: form.name.trim(),

      description: form.description.trim(),
    };

    const selected = this.selectedCategory();

    if (selected) {
      this.runMutation(
        this.categoryService.updateCategory(selected.id, request),

        'Category updated successfully',
      );
    } else {
      this.runMutation(
        this.categoryService.createCategory(request),

        'Category created successfully',

        0,
      );
    }
  }

  // Activate or Deactivate Category

  toggleStatus(category: CategoryResponse): void {
    if (this.busy() || this.showForm()) {
      return;
    }

    const action = category.active ? 'deactivate' : 'activate';

    const confirmed = window.confirm(`Are you sure you want to ${action} "${category.name}"?`);

    if (!confirmed) {
      return;
    }

    this.runMutation(
      this.categoryService.updateStatus(
        category.id,

        { active: !category.active },
      ),

      `Category ${action}d successfully`,
    );
  }

  // Previous Page

  previousPage(): void {
    const result = this.pageData();

    if (result && !result.first && !this.busy()) {
      this.loadCategories(result.page - 1);
    }
  }

  // Next Page

  nextPage(): void {
    const result = this.pageData();

    if (result && !result.last && !this.busy()) {
      this.loadCategories(result.page + 1);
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
    request: Observable<CategoryResponse>,

    message: string,

    page: number = this.pageData()?.page ?? 0,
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

          this.successMessage.set(message);

          this.loadCategories(page);
        },

        error: (error) => {
          this.errorMessage.set(this.getErrorMessage(error, 'Unable to complete operation'));
        },
      });
  }

  private resetEditor(): void {
    this.showForm.set(false);

    this.selectedCategory.set(null);

    this.categoryForm.reset();
  }

  private clearMessages(): void {
    this.errorMessage.set('');

    this.successMessage.set('');
  }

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
