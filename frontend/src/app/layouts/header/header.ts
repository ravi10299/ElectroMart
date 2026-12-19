import { Component, computed, input, output } from '@angular/core';

import { CurrentUserResponse } from '../../features/auth/models/auth.model';

@Component({
  selector: 'app-header',
  standalone: true,
  imports: [],
  templateUrl: './header.html',
  styleUrl: './header.scss',
})
export class Header {
  readonly user = input.required<CurrentUserResponse | null>();

  readonly collapsed = input(false);

  readonly mobileOpen = input(false);

  readonly toggleDesktop = output<void>();

  readonly toggleMobile = output<void>();

  readonly logoutRequested = output<void>();

  readonly initials = computed(() => {
    const name = this.user()?.fullName?.trim();

    if (!name) {
      return 'U';
    }

    return name
      .split(/\s+/)
      .slice(0, 2)
      .map((word) => word.charAt(0).toUpperCase())
      .join('');
  });

  readonly roleLabel = computed(() => {
    return this.user()?.role.replace(/_/g, ' ') ?? '';
  });

  onToggleDesktop(): void {
    this.toggleDesktop.emit();
  }

  onToggleMobile(): void {
    this.toggleMobile.emit();
  }

  onLogout(): void {
    this.logoutRequested.emit();
  }
}
