import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';

import { RouterOutlet } from '@angular/router';

import { finalize } from 'rxjs';

import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { Sidebar } from '../sidebar/sidebar';

import { Header } from '../header/header';

import { AuthService } from '../../core/services/auth.service';

import { NAVIGATION_ITEMS } from '../../core/constants/navigation.constants';

@Component({
  selector: 'app-admin-layout',
  standalone: true,
  imports: [RouterOutlet, Sidebar, Header],
  templateUrl: './admin-layout.html',
  styleUrl: './admin-layout.scss',
  host: {
    '(document:keydown.escape)': 'closeMobile()',
  },
})
export class AdminLayout implements OnInit {
  private readonly authService = inject(AuthService);

  private readonly destroyRef = inject(DestroyRef);

  readonly user = this.authService.user;

  readonly sidebarCollapsed = signal(false);

  readonly mobileOpen = signal(false);

  readonly loading = signal(false);

  readonly verified = signal(false);

  readonly errorMessage = signal('');

  readonly menuItems = computed(() => {
    const currentUser = this.user();

    if (!currentUser) {
      return [];
    }

    return NAVIGATION_ITEMS.filter((item) => item.roles.includes(currentUser.role));
  });

  ngOnInit(): void {
    this.loadCurrentUser();
  }

  loadCurrentUser(): void {
    if (this.loading()) {
      return;
    }

    this.loading.set(true);

    this.verified.set(false);

    this.errorMessage.set('');

    this.authService
      .getCurrentUser()
      .pipe(
        takeUntilDestroyed(this.destroyRef),

        finalize(() => this.loading.set(false)),
      )
      .subscribe({
        next: () => {
          this.verified.set(true);
        },

        error: () => {
          this.errorMessage.set('Unable to load your account. Please try again.');
        },
      });
  }

  toggleSidebar(): void {
    this.sidebarCollapsed.update((value) => !value);
  }

  toggleMobile(): void {
    this.mobileOpen.update((value) => !value);
  }

  closeMobile(): void {
    this.mobileOpen.set(false);
  }

  logout(): void {
    this.authService.logout();
  }
}
