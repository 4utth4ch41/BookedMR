import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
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

import { AuthStateService } from '../../core/auth/auth-state.service';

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
  private readonly authState = inject(AuthStateService);
  readonly mobileMenuOpen = signal(false);

  readonly navigationItems = computed(() => {
    const items = [
      { label: 'หน้าแรก', path: '/home' },
      { label: 'ตารางการจอง', path: '/schedule' },
      { label: 'การจองของฉัน', path: '/my-bookings' },
    ];

    if (this.authState.isAdmin()) {
      items.push({
        label: 'เชิญผู้ใช้งาน',
        path: '/admin/invitations',
      });
    }

    return items;
  });

  toggleMobileMenu(): void {
    this.mobileMenuOpen.update(open => !open);
  }

  closeMobileMenu(): void {
    this.mobileMenuOpen.set(false);
  }
}
