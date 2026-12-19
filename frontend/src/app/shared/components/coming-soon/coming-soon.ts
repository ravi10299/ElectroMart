import { Component, inject } from '@angular/core';

import { ActivatedRoute, RouterLink } from '@angular/router';

@Component({
  selector: 'app-coming-soon',
  standalone: true,
  imports: [RouterLink],

  template: `
    <div class="page">
      <h1>{{ title }}</h1>

      <p class="description">
        {{ description }}
      </p>

      <div class="coming-soon-card">
        <div class="icon">⚙️</div>

        <h2>Module Under Development</h2>

        <p>The {{ title }} module will be available in an upcoming development phase.</p>

        <a routerLink="/dashboard" class="back-button"> Back to Dashboard </a>
      </div>
    </div>
  `,

  styles: [
    `
      .page {
        max-width: 1400px;
        margin: auto;
      }

      h1 {
        margin: 0 0 10px;
        color: #0f172a;
        font-size: 28px;
      }

      .description {
        color: #64748b;
        margin-bottom: 28px;
      }

      .coming-soon-card {
        padding: 60px 24px;
        background: white;
        border: 1px solid #e2e8f0;
        border-radius: 14px;
        text-align: center;
      }

      .icon {
        font-size: 54px;
        margin-bottom: 20px;
      }

      h2 {
        color: #0f172a;
        font-size: 23px;
      }

      p {
        color: #64748b;
        line-height: 1.6;
      }

      .back-button {
        display: inline-block;
        margin-top: 24px;
        padding: 12px 24px;
        background: #2563eb;
        color: white;
        border-radius: 8px;
        text-decoration: none;
        font-size: 14px;
        font-weight: 600;
      }

      .back-button:hover {
        background: #1d4ed8;
      }
    `,
  ],
})
export class ComingSoon {
  private readonly route = inject(ActivatedRoute);

  readonly title = this.route.snapshot.data['title'] ?? 'Module';

  readonly description = this.route.snapshot.data['description'] ?? '';
}
