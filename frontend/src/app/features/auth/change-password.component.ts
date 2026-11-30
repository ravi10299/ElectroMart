import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { AbstractControl, FormControl, FormGroupDirective, NgForm, NonNullableFormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ErrorStateMatcher } from '@angular/material/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { AuthProblem, AuthService } from '../../core/auth';
import { BrandComponent } from '../shared/brand.component';
import { passwordPolicyError } from './password-policy';

function newPasswordValidator(control: AbstractControl<string>): ValidationErrors | null {
  if (!control.value) return null;
  const message = passwordPolicyError(control.value);
  return message ? { passwordPolicy: message } : null;
}

function matchingPasswords(control: AbstractControl): ValidationErrors | null {
  const value = control.get('newPassword')?.value;
  const confirmation = control.get('confirmation')?.value;
  return value && confirmation && value !== confirmation ? { passwordsDiffer: true } : null;
}

@Component({
  selector: 'em-change-password',
  imports: [ReactiveFormsModule, RouterLink, MatButtonModule, MatFormFieldModule,
    MatInputModule, MatProgressSpinnerModule, BrandComponent],
  templateUrl: './change-password.component.html',
  styleUrl: './change-password.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ChangePasswordComponent {
  readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly formBuilder = inject(NonNullableFormBuilder);
  readonly busy = signal(false);
  readonly showPasswords = signal(false);
  readonly error = signal('');
  readonly form = this.formBuilder.group({
    currentPassword: ['', Validators.required],
    newPassword: ['', [Validators.required, newPasswordValidator]],
    confirmation: ['', Validators.required],
  }, { validators: matchingPasswords });
  readonly confirmationMatcher: ErrorStateMatcher = {
    isErrorState: (control: FormControl | null, form: FormGroupDirective | NgForm | null): boolean =>
      !!(control && (control.touched || form?.submitted) && (control.invalid || control.parent?.hasError('passwordsDiffer'))),
  };

  constructor() {
    inject(DestroyRef).onDestroy(() => this.form.reset());
  }

  async updatePassword(): Promise<void> {
    if (this.busy()) return;
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    this.busy.set(true);
    this.error.set('');
    const { currentPassword, newPassword } = this.form.getRawValue();
    try {
      await this.auth.changePassword(currentPassword, newPassword);
      this.form.reset();
      await this.router.navigateByUrl('/login');
    } catch (error: unknown) {
      this.error.set(error instanceof AuthProblem ? error.message : 'We could not update your password. Please try again.');
    } finally { this.busy.set(false); }
  }

  async signOut(): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true);
    try { await this.auth.logout(); }
    catch (error: unknown) {
      this.error.set(error instanceof AuthProblem ? error.message : 'Server sign-out could not be confirmed. Please reconnect and try again.');
    } finally { this.busy.set(false); }
  }
}
