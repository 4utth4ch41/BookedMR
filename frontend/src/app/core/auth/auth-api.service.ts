import { inject, Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';

import { API_CONFIG } from '../config/api.config';

import {
  ActivateAccountRequest,
  AuthResponse,
  ChangePasswordRequest,
  CsrfResponse,
  ForgotPasswordRequest,
  InvitationRequest,
  InvitationResponse,
  LoginRequest,
  ResetPasswordRequest,
} from './models/auth.models';

@Injectable({ providedIn: 'root' })
export class AuthApiService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = API_CONFIG.authUrl;
  private readonly options = { withCredentials: true };

  getCsrfToken() {
    return this.http.get<CsrfResponse>(
      `${this.baseUrl}/csrf`,
      this.options,
    );
  }

  login(request: LoginRequest) {
    return this.http.post<AuthResponse>(
      `${this.baseUrl}/login`,
      request,
      this.options,
    );
  }

  refresh() {
    return this.http.post<AuthResponse>(
      `${this.baseUrl}/refresh`,
      null,
      this.options,
    );
  }

  logout() {
    return this.http.post<void>(
      `${this.baseUrl}/logout`,
      null,
      this.options,
    );
  }

  activate(request: ActivateAccountRequest) {
    return this.http.post<void>(
      `${this.baseUrl}/activate`,
      request,
      this.options,
    );
  }

  forgotPassword(request: ForgotPasswordRequest) {
    return this.http.post<void>(
      `${this.baseUrl}/forgot-password`,
      request,
      this.options,
    );
  }

  resetPassword(request: ResetPasswordRequest) {
    return this.http.post<void>(
      `${this.baseUrl}/reset-password`,
      request,
      this.options,
    );
  }

  changePassword(request: ChangePasswordRequest) {
    return this.http.post<void>(
      `${this.baseUrl}/change-password`,
      request,
      this.options,
    );
  }

  inviteUser(request: InvitationRequest) {
    return this.http.post<InvitationResponse>(
      `${this.baseUrl}/admin/invitations`,
      request,
      this.options,
    );
  }

  resendInvitation(userId: number) {
    return this.http.post<void>(
      `${this.baseUrl}/admin/invitations/${userId}/resend`,
      null,
      this.options,
    );
  }

  unlockUser(userId: number) {
    return this.http.post<void>(
      `${this.baseUrl}/admin/users/${userId}/unlock`,
      null,
      this.options,
    );
  }
}
