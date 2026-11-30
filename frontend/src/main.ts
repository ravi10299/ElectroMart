import { bootstrapApplication } from '@angular/platform-browser';
import { appConfig } from './app/app.config';
import { App } from './app/app';

bootstrapApplication(App, appConfig)
  .catch(() => {
    const root = document.querySelector('app-root');
    if (root) root.textContent = 'ElectroMart could not start. Reload the page or contact your administrator.';
  });
