import { Component, DestroyRef, inject, signal } from '@angular/core';

import {
  AbstractControl,
  FormBuilder,
  ReactiveFormsModule,
  ValidationErrors,
  ValidatorFn,
  Validators,
} from '@angular/forms';

import { RouterLink } from '@angular/router';

import { HttpErrorResponse } from '@angular/common/http';

import { finalize } from 'rxjs';

import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { AuthService } from '../../../core/services/auth.service';

import { RegisterRequest, RegisterResponse } from '../models/auth.model';

// Password Confirmation Validator
const passwordMatchValidator: ValidatorFn = (control: AbstractControl): ValidationErrors | null => {
  const password = control.get('password')?.value;

  const confirmPassword = control.get('confirmPassword')?.value;

  if (!password || !confirmPassword) {
    return null;
  }

  return password === confirmPassword ? null : { passwordMismatch: true };
};

// BCrypt Password Byte Limit Validator
const passwordByteValidator: ValidatorFn = (control: AbstractControl): ValidationErrors | null => {
  const password = control.value;

  if (!password) {
    return null;
  }

  const bytes = new TextEncoder().encode(password).length;

  return bytes <= 72 ? null : { passwordTooLong: true };
};

@Component({
  selector: 'app-register',
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './register.html',
  styleUrl: './register.scss',
})
export class Register {
  private readonly fb = inject(FormBuilder);

  private readonly authService = inject(AuthService);

  private readonly destroyRef = inject(DestroyRef);

  loading = signal(false);

  errorMessage = signal('');

  showPassword = signal(false);

  registeredShop = signal<RegisterResponse | null>(null);

  registerForm = this.fb.nonNullable.group(
    {
      shopCode: [
        '',
        [
          Validators.required,
          Validators.minLength(3),
          Validators.maxLength(30),
          Validators.pattern(/^[A-Za-z0-9-]+$/),
        ],
      ],

      shopName: ['', [Validators.required, Validators.maxLength(150), Validators.pattern(/\S/)]],

      fullName: ['', [Validators.required, Validators.maxLength(100), Validators.pattern(/\S/)]],

      email: ['', [Validators.required, Validators.email, Validators.maxLength(150)]],

      phone: ['', [Validators.maxLength(20)]],

      city: ['', [Validators.maxLength(100)]],

      state: ['', [Validators.maxLength(100)]],

      password: [
        '',
        [
          Validators.required,
          Validators.minLength(12),
          Validators.maxLength(72),
          passwordByteValidator,
        ],
      ],

      confirmPassword: ['', [Validators.required]],
    },
    {
      validators: passwordMatchValidator,
    },
  );

  onSubmit(): void {
    if (this.loading() || this.registeredShop()) {
      return;
    }

    this.errorMessage.set('');

    if (this.registerForm.invalid) {
      this.registerForm.markAllAsTouched();

      return;
    }

    this.loading.set(true);

    const form = this.registerForm.getRawValue();

    const request: RegisterRequest = {
      shopCode: form.shopCode.trim().toUpperCase(),

      shopName: form.shopName.trim(),

      fullName: form.fullName.trim(),

      email: form.email.trim().toLowerCase(),

      phone: form.phone.trim(),

      city: form.city.trim(),

      state: form.state.trim(),

      password: form.password,
    };

    this.authService
      .register(request)
      .pipe(
        takeUntilDestroyed(this.destroyRef),

        finalize(() => this.loading.set(false)),
      )
      .subscribe({
        next: (response) => {
          this.registeredShop.set(response);

          this.registerForm.reset();
        },

        error: (error: HttpErrorResponse) => {
          this.errorMessage.set(
            error.status === 0
              ? 'Unable to connect to backend'
              : error.error?.message || 'Registration failed. Please try again.',
          );
        },
      });
  }

  togglePassword(): void {
    this.showPassword.update((value) => !value);
  }
}
