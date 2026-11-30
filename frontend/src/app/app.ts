import { Component, effect, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import { AuthService } from './core/auth';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet],
  template: '<router-outlet />',
})
export class App {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly currentUrl = toSignal(
    this.router.events.pipe(
      filter((event): event is NavigationEnd => event instanceof NavigationEnd),
      map((event) => event.urlAfterRedirects),
    ),
    { initialValue: this.router.url },
  );

  constructor() {
    void this.auth.initialize();
    effect(() => {
      const state = this.auth.state();
      const user = this.auth.user();
      const url = this.currentUrl();
      if (state === 'initializing') return;
      if (!user && (url.startsWith('/account') || url.startsWith('/catalog'))) {
        void this.router.navigateByUrl('/login', { replaceUrl: true });
      } else if (user?.mustChangePassword && url !== '/account/password') {
        void this.router.navigateByUrl('/account/password', { replaceUrl: true });
      } else if (user && url === '/login') {
        void this.router.navigateByUrl('/account', { replaceUrl: true });
      }
    });
  }
}
