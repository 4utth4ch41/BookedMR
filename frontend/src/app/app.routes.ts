import { inject } from '@angular/core';
import { AuthService } from './core/auth/auth.service';
import { Routes } from '@angular/router';
import { adminGuard, authGuard, guestGuard } from './core/guards/auth.guards';

export const routes: Routes = [
  {
    path: '',
    pathMatch: 'full',
    redirectTo: 'login',
  },

  // Public Authentication Routes
  {
    path: '',
    loadComponent: () =>
      import('./layouts/auth-layout/auth-layout')
        .then(m => m.AuthLayout),

    children: [
      {
        path: 'login',
        canActivate: [guestGuard],
        runGuardsAndResolvers: 'always',
        title: 'เข้าสู่ระบบ | BookedMR',
        loadComponent: () =>
          import('./features/auth/pages/login/login')
            .then(m => m.Login),
      },
      {
        path: 'activate',
        title: 'เปิดใช้งานบัญชี | BookedMR',
        loadComponent: () =>
          import('./features/auth/pages/activate/activate')
            .then(m => m.Activate),
      },
      {
        path: 'forgot-password',
        title: 'ลืมรหัสผ่าน | BookedMR',
        loadComponent: () =>
          import('./features/auth/pages/forgot-password/forgot-password')
            .then(m => m.ForgotPassword),
      },
      {
        path: 'reset-password',
        canDeactivate: [() => inject(AuthService).confirmSessionAfterReset()],
        title: 'ตั้งรหัสผ่านใหม่ | BookedMR',
        loadComponent: () =>
          import('./features/auth/pages/reset-password/reset-password')
            .then(m => m.ResetPassword),
      },
    ],
  },

  // Main Application Routes
  {
    path: '',
    canActivateChild: [authGuard],
    loadComponent: () =>
      import('./layouts/main-layout/main-layout')
        .then(m => m.MainLayout),

    children: [
      {
        path: 'home',
        runGuardsAndResolvers: 'always',
        title: 'หน้าแรก | BookedMR',
        loadComponent: () =>
          import('./features/home/pages/home/home')
            .then(m => m.Home),
      },
      {
        path: 'schedule',
        runGuardsAndResolvers: 'always',
        title: 'ตารางการจอง | BookedMR',
        loadComponent: () =>
          import('./features/availability/pages/schedule/schedule')
            .then(m => m.Schedule),
      },
      {
        path: 'my-bookings',
        runGuardsAndResolvers: 'always',
        title: 'การจองของฉัน | BookedMR',
        loadComponent: () =>
          import('./features/booking-management/pages/my-bookings/my-bookings')
            .then(m => m.MyBookings),
      },
      {
        path: 'profile',
        runGuardsAndResolvers: 'always',
        title: 'ข้อมูลส่วนตัว | BookedMR',
        loadComponent: () =>
          import('./features/user-management/pages/my-profile/my-profile')
            .then(m => m.MyProfile),
      },
      {
        path: 'change-password',
        runGuardsAndResolvers: 'always',
        title: 'เปลี่ยนรหัสผ่าน | BookedMR',
        loadComponent: () =>
          import('./features/auth/pages/change-password/change-password')
            .then(m => m.ChangePassword),
      },
      {
        path: 'admin/users',
        canActivate: [adminGuard],
        runGuardsAndResolvers: 'always',
        title: 'จัดการผู้ใช้งาน | BookedMR',
        loadComponent: () =>
          import('./features/user-management/pages/user-list/user-list')
            .then(m => m.UserList),
      },
      {
        path: 'admin/users/:id',
        canActivate: [adminGuard],
        runGuardsAndResolvers: 'always',
        title: 'รายละเอียดผู้ใช้งาน | BookedMR',
        loadComponent: () =>
          import('./features/user-management/pages/user-detail/user-detail')
            .then(m => m.UserDetailPage),
      },
      {
        path: 'admin/invitations',
        canActivate: [adminGuard],
        runGuardsAndResolvers: 'always',
        title: 'เชิญผู้ใช้งาน | BookedMR',
        loadComponent: () =>
          import('./features/auth/pages/admin-invitations/admin-invitations')
            .then(m => m.AdminInvitations),
      },
      {
        path: 'admin/buildings',
        canActivate: [adminGuard],
        runGuardsAndResolvers: 'always',
        title: 'จัดการอาคารและชั้น | BookedMR',
        loadComponent: () =>
          import('./features/location-management/pages/building-list/building-list')
            .then(m => m.BuildingList),
      },
      {
        path: 'admin/buildings/:id',
        canActivate: [adminGuard],
        runGuardsAndResolvers: 'always',
        title: 'รายละเอียดอาคาร | BookedMR',
        loadComponent: () =>
          import('./features/location-management/pages/building-detail/building-detail')
            .then(m => m.BuildingDetail),
      },
      {
        path: 'admin/rooms',
        canActivate: [adminGuard],
        runGuardsAndResolvers: 'always',
        title: 'จัดการห้องประชุม | BookedMR',
        loadComponent: () =>
          import('./features/room-management/pages/room-list/room-list')
            .then(m => m.RoomList),
      },
      {
        path: 'admin/rooms/:id',
        canActivate: [adminGuard],
        runGuardsAndResolvers: 'always',
        title: 'รายละเอียดห้องประชุม | BookedMR',
        loadComponent: () =>
          import('./features/room-management/pages/room-detail/room-detail')
            .then(m => m.RoomDetail),
      },
      {
        path: 'admin/equipment',
        canActivate: [adminGuard],
        runGuardsAndResolvers: 'always',
        title: 'จัดการอุปกรณ์ | BookedMR',
        loadComponent: () =>
          import('./features/room-management/pages/equipment-list/equipment-list')
            .then(m => m.EquipmentList),
      },
      {
        path: 'admin/operating-hours',
        canActivate: [adminGuard],
        runGuardsAndResolvers: 'always',
        title: 'เวลาเปิด–ปิดบริการ | BookedMR',
        loadComponent: () =>
          import('./features/room-management/pages/operating-hours/operating-hours')
            .then(m => m.OperatingHoursPage),
      },
    ],
  },

  // Fallback Route
  {
    path: '**',
    redirectTo: 'login',
  },
];
