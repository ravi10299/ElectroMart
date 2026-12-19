import { Component } from '@angular/core';

import { Dashboard } from '../dashboard/dashboard';

import { Notifications } from './notifications';

@Component({
  selector: 'app-dashboard-page',

  standalone: true,

  imports: [Dashboard, Notifications],

  template: `
    <app-notifications [compact]="true" />

    <app-dashboard />
  `,
})
export class DashboardPage {}
