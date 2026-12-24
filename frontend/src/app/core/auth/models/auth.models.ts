// User role
export type UserRole = 'EMPLOYEE' | 'ADMIN';

// Login
export interface LoginRequest {
  username: string;
  password: string;
}

// Login and refresh response
export interface AuthResponse {
  accessToken: string;
  expiresAt: string;
  sessionExpiresAt: string;
  userId: number;
  role: UserRole;
}

// CSRF
export interface CsrfResponse {
  token: string;
}

// Invitation
export interface InvitationRequest {
  reason?: string;
  username: string;
  email: string;
  firstName: string;
  lastName: string;
  role: UserRole;
}

export interface InvitationResponse {
  userId: number;
}

// Account activation
export interface ActivateAccountRequest {
  token: string;
  password: string;
}

// Forgot password
export interface ForgotPasswordRequest {
  email: string;
}

// Reset password
export interface ResetPasswordRequest {
  token: string;
  password: string;
}

// Change password
export interface ChangePasswordRequest {
  currentPassword: string;
  password: string;
}

// API error
export interface AuthErrorResponse {
  error: string;
}