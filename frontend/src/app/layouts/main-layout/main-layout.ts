import { AvatarService } from '../../features/user-management/services/avatar.service';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  signal,
} from '@angular/core';

import {
  Router,
  RouterLink,
  RouterLinkActive,
  RouterOutlet,
} from '@angular/router';

import {
  LucideCalendarDays,
  LucideMenu,
  LucideX,
} from '@lucide/angular';

import { NgTemplateOutlet } from '@angular/common';
import { finalize } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { AuthGenerationService } from '../../core/auth/auth-generation.service';

@Component({
  selector: 'app-main-layout',
  providers: [AvatarService],
  imports: [
    NgTemplateOutlet,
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
  readonly avatar = inject(AvatarService);
  private readonly auth = inject(AuthService);
  private readonly generation = inject(AuthGenerationService);
  private readonly marker = this.generation.capture();
  private readonly router = inject(Router);
  readonly loggingOut = signal(false);
  readonly logoutError = signal('');
  readonly accountOpen = signal(false);
  readonly canDisplay = computed(() =>
    this.auth.hasSession() && this.generation.isCurrent(this.marker)
  );
  readonly mobileMenuOpen = signal(false);

  readonly navigationItems = computed(() => {
    const items = [
      { label: 'หน้าแรก', path: '/home' },
      { label: 'ตารางการจอง', path: '/schedule' },
      { label: 'การจองของฉัน', path: '/my-bookings' },
    ];

    if (this.auth.isAdmin()) {
      items.push(
        {
          label: 'จัดการผู้ใช้งาน',
          path: '/admin/users',
        },
        {
          label: 'จัดการอาคารและชั้น',
          path: '/admin/buildings',
        },
        {
          label: 'จัดการห้องประชุม',
          path: '/admin/rooms',
        },
      );
    }

    return items;
  });

  constructor() {
    effect(() => {
      if (!this.canDisplay()) {
        void this.router.navigateByUrl('/login', { replaceUrl: true });
      }
    });
  }

  logout(): void {
    if (this.loggingOut() || !this.generation.isCurrent(this.marker)) return;
    this.loggingOut.set(true);
    this.logoutError.set('');
    this.auth.logout().pipe(finalize(() => this.loggingOut.set(false))).subscribe({
      error: () => {
        if (this.generation.isCurrent(this.marker)) {
          this.logoutError.set('ออกจากระบบไม่สำเร็จ กรุณาตรวจสอบการเชื่อมต่อแล้วลองใหม่');
        }
      },
    });
  }

  toggleMobileMenu(): void {
    this.accountOpen.set(false);
    this.mobileMenuOpen.update(open => !open);
  }

  closeMobileMenu(): void {
    this.mobileMenuOpen.set(false);
    this.accountOpen.set(false);
  }
}
