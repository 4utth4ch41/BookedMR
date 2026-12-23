import {
  ChangeDetectionStrategy,
  Component,
  signal,
} from '@angular/core';

import {
  RouterLink,
  RouterLinkActive,
  RouterOutlet,
} from '@angular/router';

import {
  LucideCalendarDays,
  LucideMenu,
  LucideX,
} from '@lucide/angular';

@Component({
  selector: 'app-main-layout',
  imports: [
    RouterOutlet,
    RouterLink,
    RouterLinkActive,
    LucideCalendarDays,
    LucideMenu,
    LucideX,
  ],
  templateUrl: './main-layout.html',
  styleUrl: './main-layout.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MainLayout {
  readonly mobileMenuOpen = signal(false);

  readonly navigationItems = [
    { label: 'หน้าแรก', path: '/home' },
    { label: 'ตารางการจอง', path: '/schedule' },
    { label: 'การจองของฉัน', path: '/my-bookings' },
  ] as const;

  toggleMobileMenu(): void {
    this.mobileMenuOpen.update(open => !open);
  }

  closeMobileMenu(): void {
    this.mobileMenuOpen.set(false);
  }
}
