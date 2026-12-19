import { Component, input, output } from '@angular/core';

import { RouterLink, RouterLinkActive } from '@angular/router';

import { NavigationItem } from '../../core/constants/navigation.constants';

@Component({
  selector: 'app-sidebar',
  standalone: true,
  imports: [RouterLink, RouterLinkActive],
  templateUrl: './sidebar.html',
  styleUrl: './sidebar.scss',
})
export class Sidebar {
  readonly items = input.required<readonly NavigationItem[]>();

  readonly collapsed = input(false);

  readonly navigationSelected = output<void>();

  onNavigate(): void {
    this.navigationSelected.emit();
  }
}
