import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';

import {
  AbstractControl,
  FormBuilder,
  ReactiveFormsModule,
  ValidationErrors,
  ValidatorFn,
  Validators,
} from '@angular/forms';

import { HttpErrorResponse } from '@angular/common/http';

import { Observable, finalize } from 'rxjs';

import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { EmployeeService } from '../services/employee.service';

import {
  EmployeeResponse,
  EmployeeRole,
  EmployeeCreateRequest,
  EmployeeUpdateRequest,
} from '../models/employee.model';

import { PageResponse } from '../../../shared/models/page-response.model';

const passwordByteValidator: ValidatorFn = (control: AbstractControl): ValidationErrors | null => {
  if (!control.value) {
    return null;
  }

  const bytes = new TextEncoder().encode(control.value).length;

  return bytes <= 72 ? null : { passwordTooLong: true };
};

@Component({
  selector: 'app-employees',
  standalone: true,
  imports: [ReactiveFormsModule],
  templateUrl: './employees.html',
  styleUrl: './employees.scss',
})
export class Employees implements OnInit {
  private readonly fb = inject(FormBuilder);

  private readonly employeeService = inject(EmployeeService);

  private readonly destroyRef = inject(DestroyRef);

  readonly pageData = signal<PageResponse<EmployeeResponse> | null>(null);

  readonly selectedEmployee = signal<EmployeeResponse | null>(null);

  readonly loading = signal(false);

  readonly saving = signal(false);

  readonly busy = computed(() => this.loading() || this.saving());

  readonly listError = signal('');

  readonly actionError = signal('');

  readonly successMessage = signal('');

  readonly mode = signal<'create' | 'edit' | 'password' | null>(null);

  readonly roles: readonly EmployeeRole[] = ['MANAGER', 'CASHIER', 'STAFF', 'ACCOUNTANT'];

  private appliedSearch = '';

  private readonly pageSize = 10;

  readonly searchForm = this.fb.nonNullable.group({
    search: ['', Validators.maxLength(150)],
  });

  readonly employeeForm = this.fb.nonNullable.group({
    fullName: ['', [Validators.required, Validators.maxLength(100), Validators.pattern(/\S/)]],

    email: ['', [Validators.required, Validators.email, Validators.maxLength(150)]],

    phone: ['', Validators.maxLength(20)],

    role: this.fb.nonNullable.control<EmployeeRole>('STAFF', Validators.required),

    password: [
      '',
      [
        Validators.required,
        Validators.pattern(/\S/),
        Validators.minLength(12),
        Validators.maxLength(72),
        passwordByteValidator,
      ],
    ],
  });

  readonly passwordForm = this.fb.nonNullable.group({
    password: [
      '',
      [
        Validators.required,
        Validators.pattern(/\S/),
        Validators.minLength(12),
        Validators.maxLength(72),
        passwordByteValidator,
      ],
    ],
  });

  ngOnInit(): void {
    this.loadEmployees();
  }

  // Load Employee List

  loadEmployees(page: number = 0): void {
    if (this.loading()) {
      return;
    }

    this.loading.set(true);

    this.listError.set('');

    this.employeeService

      .getEmployees(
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
          this.listError.set(this.getErrorMessage(error, 'Unable to load employees'));
        },
      });
  }

  // Search Employees

  searchEmployees(): void {
    if (this.busy() || this.searchForm.invalid) {
      return;
    }

    this.appliedSearch = this.searchForm.controls.search.value.trim();

    this.loadEmployees(0);
  }

  // Clear Search

  clearSearch(): void {
    if (this.busy()) {
      return;
    }

    this.searchForm.reset();

    this.appliedSearch = '';

    this.loadEmployees(0);
  }

  // Previous Page

  previousPage(): void {
    const result = this.pageData();

    if (result && !result.first && !this.busy()) {
      this.loadEmployees(result.page - 1);
    }
  }

  // Next Page

  nextPage(): void {
    const result = this.pageData();

    if (result && !result.last && !this.busy()) {
      this.loadEmployees(result.page + 1);
    }
  }

  // Open Create Employee Form

  openCreate(): void {
    if (this.busy()) {
      return;
    }

    this.clearMessages();

    this.clearEditor();

    this.employeeForm.enable();

    this.employeeForm.reset();

    this.mode.set('create');
  }

  // Open Edit Employee Form

  openEdit(employee: EmployeeResponse): void {
    if (this.busy() || employee.role === 'SHOP_ADMIN') {
      return;
    }

    this.clearMessages();

    this.clearEditor();

    this.selectedEmployee.set(employee);

    this.employeeForm.enable();

    this.employeeForm.reset({
      fullName: employee.fullName,

      email: employee.email,

      phone: employee.phone ?? '',

      role: employee.role,

      password: '',
    });

    this.employeeForm.controls.email.disable();

    this.employeeForm.controls.password.disable();

    this.mode.set('edit');
  }

  // Create or Update Employee

  saveEmployee(): void {
    if (this.busy()) {
      return;
    }

    this.clearMessages();

    if (this.employeeForm.invalid) {
      this.employeeForm.markAllAsTouched();

      this.actionError.set('Please correct the highlighted fields');

      return;
    }

    const form = this.employeeForm.getRawValue();

    if (this.mode() === 'create') {
      const request: EmployeeCreateRequest = {
        fullName: form.fullName.trim(),

        email: form.email.trim().toLowerCase(),

        phone: form.phone.trim(),

        role: form.role,

        password: form.password,
      };

      this.runMutation(
        this.employeeService.createEmployee(request),

        'Employee created successfully',

        0,
      );
    } else if (this.mode() === 'edit') {
      const employee = this.selectedEmployee();

      if (!employee) {
        return;
      }

      const request: EmployeeUpdateRequest = {
        fullName: form.fullName.trim(),

        phone: form.phone.trim(),

        role: form.role,
      };

      this.runMutation(
        this.employeeService.updateEmployee(employee.id, request),

        'Employee updated successfully',
      );
    }
  }

  // Activate or Deactivate Employee

  toggleStatus(employee: EmployeeResponse): void {
    if (this.busy() || employee.role === 'SHOP_ADMIN') {
      return;
    }

    const action = employee.active ? 'deactivate' : 'activate';

    const confirmed = window.confirm(`Are you sure you want to ${action} ${employee.fullName}?`);

    if (!confirmed) {
      return;
    }

    this.runMutation(
      this.employeeService.updateStatus(
        employee.id,

        { active: !employee.active },
      ),

      `Employee ${action}d successfully`,
    );
  }

  // Open Reset Password Form

  openPassword(employee: EmployeeResponse): void {
    if (this.busy() || employee.role === 'SHOP_ADMIN') {
      return;
    }

    this.clearMessages();

    this.clearEditor();

    this.selectedEmployee.set(employee);

    this.passwordForm.reset();

    this.mode.set('password');
  }

  // Reset Employee Password

  savePassword(): void {
    if (this.busy() || this.mode() !== 'password') {
      return;
    }

    this.clearMessages();

    if (this.passwordForm.invalid) {
      this.passwordForm.markAllAsTouched();

      this.actionError.set('Please enter a valid password');

      return;
    }

    const employee = this.selectedEmployee();

    if (!employee) {
      return;
    }

    this.runMutation(
      this.employeeService.resetPassword(
        employee.id,

        this.passwordForm.getRawValue(),
      ),

      'Employee password reset successfully',
    );
  }

  // Close Employee Editor

  closeEditor(): void {
    if (this.saving()) {
      return;
    }

    this.clearEditor();

    this.clearMessages();
  }

  // Reusable Mutation Handler

  private runMutation(
    request: Observable<EmployeeResponse>,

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
          this.clearEditor();

          this.successMessage.set(message);

          this.loadEmployees(page);
        },

        error: (error) => {
          this.actionError.set(this.getErrorMessage(error, 'Unable to complete operation'));
        },
      });
  }

  private clearEditor(): void {
    this.mode.set(null);

    this.selectedEmployee.set(null);

    this.employeeForm.enable();

    this.employeeForm.reset();

    this.passwordForm.reset();
  }

  private clearMessages(): void {
    this.actionError.set('');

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
