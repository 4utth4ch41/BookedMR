import { inject, Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';

import { API_CONFIG } from '../../../core/config/api.config';

import {
  UserQuery,
  UserPage,
  UserProfile,
  UserDetail,
  ProfileUpdate,
  EmailUpdate,
  StatusUpdate,
  ConfirmedAction,
  SecurityHistoryPage,
} from '../models/user.models';

@Injectable({ providedIn: 'root' })
export class UserApiService {
  private readonly http = inject(HttpClient);

  private readonly baseUrl = `${API_CONFIG.baseUrl}/admin/users`;
  private readonly profileUrl = `${API_CONFIG.baseUrl}/users/me`;
  private readonly authUrl = API_CONFIG.authUrl;

  private readonly options = { withCredentials: true };

  // รายชื่อผู้ใช้งาน: ค้นหา กรอง เรียงลำดับ และแบ่งหน้า
  getUsers(query: UserQuery) {
    let params = new HttpParams()
      .set('page', query.page)
      .set('size', query.size)
      .set('sort', query.sort);

    if (query.keyword.trim()) {
      params = params.set('keyword', query.keyword.trim());
    }

    if (query.role) {
      params = params.set('role', query.role);
    }

    if (query.status) {
      params = params.set('status', query.status);
    }

    if (query.locked !== null) {
      params = params.set('locked', query.locked);
    }

    return this.http.get<UserPage>(this.baseUrl, {
      ...this.options,
      params,
    });
  }

  // รายละเอียดผู้ใช้งานสำหรับ Admin
  getUser(id: number) {
    return this.http.get<UserDetail>(
      `${this.baseUrl}/${id}`,
      this.options,
    );
  }

  // แก้ไขชื่อและนามสกุลของ Employee
  updateProfile(id: number, request: ProfileUpdate) {
    return this.http.patch<UserDetail>(
      `${this.baseUrl}/${id}/profile`,
      request,
      this.options,
    );
  }

  // เปลี่ยนอีเมลโดย Admin
  changeEmail(id: number, request: EmailUpdate) {
    return this.http.patch<UserDetail>(
      `${this.baseUrl}/${id}/email`,
      request,
      this.options,
    );
  }

  // เปลี่ยนสถานะบัญชี
  changeStatus(id: number, request: StatusUpdate) {
    return this.http.patch<UserDetail>(
      `${this.baseUrl}/${id}/status`,
      request,
      this.options,
    );
  }

  // เลื่อนสิทธิ์เป็น Admin
  promote(id: number, request: ConfirmedAction) {
    return this.http.post<UserDetail>(
      `${this.baseUrl}/${id}/promote`,
      request,
      this.options,
    );
  }

  // ปลดล็อกบัญชี พร้อมเหตุผล
  unlock(id: number, reason: string) {
    return this.http.post<void>(
      `${this.authUrl}/admin/users/${id}/unlock`,
      { reason },
      this.options,
    );
  }

  // ส่งคำเชิญใหม่
  resendInvitation(id: number) {
    return this.http.post<void>(
      `${this.authUrl}/admin/invitations/${id}/resend`,
      null,
      this.options,
    );
  }

  // ประวัติความปลอดภัยและกิจกรรม
  getSecurityHistory(
    id: number,
    page = 0,
    size = 10,
    eventType = '',
  ) {
    let params = new HttpParams()
      .set('page', page)
      .set('size', size);

    if (eventType) {
      params = params.set('eventType', eventType);
    }

    return this.http.get<SecurityHistoryPage>(
      `${this.baseUrl}/${id}/security-history`,
      { ...this.options, params },
    );
  }

  // โปรไฟล์ของตนเอง
  getMe() {
    return this.http.get<UserProfile>(
      this.profileUrl,
      this.options,
    );
  }

  updateMe(request: ProfileUpdate) {
    return this.http.patch<UserProfile>(
      this.profileUrl,
      request,
      this.options,
    );
  }
}
