import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { AuthProblem, AuthService } from '../../core/auth';
import { BrandComponent } from '../shared/brand.component';

@Component({
  selector: 'em-account',
  imports: [RouterLink, MatButtonModule, BrandComponent],
  templateUrl: './account.component.html',
  styleUrl: './account.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AccountComponent {
  readonly auth = inject(AuthService);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly confirmingAll = signal(false);
  readonly initial = computed(() => (Array.from(this.auth.user()?.displayName || this.auth.user()?.username || 'E')[0] ?? 'E').toUpperCase());

  async signOut(all = false): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    try { await this.auth.logout(all); }
    catch (error: unknown) {
      this.error.set(error instanceof AuthProblem ? error.message : 'Server sign-out could not be confirmed. Please reconnect and try again.');
    } finally { this.busy.set(false); }
  }
}
