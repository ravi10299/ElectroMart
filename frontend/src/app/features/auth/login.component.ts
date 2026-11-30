import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { AuthProblem, AuthService } from '../../core/auth';
import { BrandComponent } from '../shared/brand.component';

@Component({
  selector: 'em-login',
  imports: [ReactiveFormsModule, MatButtonModule, MatFormFieldModule, MatInputModule,
    MatProgressSpinnerModule, BrandComponent],
  templateUrl: './login.component.html',
  styleUrl: './login.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LoginComponent {
  readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly formBuilder = inject(NonNullableFormBuilder);
  readonly busy = signal(false);
  readonly showPassword = signal(false);
  readonly error = signal('');
  readonly errorCode = signal('');
  readonly existingSession = computed(() => this.errorCode() === 'AUTH_SESSION_EXISTS');
  readonly needsCleanup = computed(() => this.auth.needsCleanup() || this.errorCode() === 'SESSION_UNCONFIRMED');
  readonly disabled = computed(() => this.busy() || this.auth.state() === 'initializing'
    || this.auth.state() === 'blocked');
  readonly form = this.formBuilder.group({
    username: ['', [Validators.required, Validators.pattern(/^[A-Za-z0-9][A-Za-z0-9._-]{2,99}$/)]],
    password: ['', Validators.required],
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => this.form.controls.password.reset(''));
  }

  async signIn(): Promise<void> {
    if (this.disabled() || this.needsCleanup()) return;
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    this.busy.set(true);
    this.error.set('');
    this.errorCode.set('');
    const { username, password } = this.form.getRawValue();
    try {
      await this.auth.login(username, password);
      await this.goToAccount();
    } catch (error: unknown) {
      this.report(error);
    } finally {
      // The password exists only in this form and the in-flight request.
      this.form.controls.password.reset('');
      this.busy.set(false);
    }
  }

  async resume(): Promise<void> {
    if (this.disabled() || this.needsCleanup()) return;
    this.busy.set(true);
    this.error.set('');
    this.errorCode.set('');
    try {
      await this.auth.resume();
      await this.goToAccount();
    } catch (error: unknown) { this.report(error); }
    finally { this.busy.set(false); }
  }

  async clearSession(): Promise<void> {
    if (this.disabled()) return;
    this.busy.set(true);
    this.error.set('');
    this.errorCode.set('');
    try { await this.auth.logout(); }
    catch (error: unknown) { this.report(error); }
    finally { this.busy.set(false); }
  }

  private async goToAccount(): Promise<void> {
    if (this.auth.user()) {
      await this.router.navigateByUrl(this.auth.user()?.mustChangePassword ? '/account/password' : '/account');
    }
  }

  private report(error: unknown): void {
    this.error.set(error instanceof AuthProblem ? error.message : 'We could not complete that request. Please try again.');
    this.errorCode.set(error instanceof AuthProblem ? error.code : 'UNEXPECTED');
  }
}
