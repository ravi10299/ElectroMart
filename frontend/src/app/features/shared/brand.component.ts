import { ChangeDetectionStrategy, Component, input } from '@angular/core';

@Component({
  selector: 'em-brand',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <span class="brand" [class.brand--light]="tone() === 'light'">
      <svg class="brand-mark" viewBox="0 0 40 40" fill="none" aria-hidden="true">
        <rect width="40" height="40" rx="12" fill="currentColor" />
        <path d="M23 7 12 22h8l-3 11 12-16h-8l2-10Z" fill="#fff" />
        <circle cx="32" cy="8" r="4" fill="#f58c45" />
      </svg>
      <span class="brand-name">Electro<span>Mart</span></span>
    </span>
  `,
  styles: `
    :host { display: inline-block; }
    .brand { display: inline-flex; align-items: center; gap: 11px; color: var(--em-ink); }
    .brand-mark { width: 40px; height: 40px; flex-shrink: 0; }
    .brand-name { font-size: 23px; font-weight: 760; letter-spacing: -1px; line-height: 1; }
    .brand-name span { font-weight: 450; }
    .brand--light { color: white; }
    .brand--light .brand-mark { color: #3564ed; }
  `,
})
export class BrandComponent {
  readonly tone = input<'dark' | 'light'>('dark');
}
