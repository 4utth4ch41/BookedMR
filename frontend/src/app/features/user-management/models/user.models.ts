import { UserRole } from '../../../core/auth/models/auth.models';

export type UserStatus =
  | 'PENDING_ACTIVATION'
  | 'ACTIVE'
  | 'SUSPENDED'
  | 'INACTIVE';

export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface UserProfile {
  id: number;
  username: string;
  firstName: string;
  lastName: string;
  email: string;
  role: UserRole;
  status: UserStatus;
  createdAt: string;
}

export interface UserSummary extends UserProfile {
  locked: boolean;
}

export interface SecurityDetail {
  failedAttempts: number | null;
  lastSuccessfulLoginAt: string | null;
  lastFailedAt: string | null;
  lockedAt: string | null;
  lastUnlockedAt: string | null;
  lastUnlockedBy: number | null;
}

export interface UserDetail {
  profile: UserProfile;
  locked: boolean | null;
  activatedAt: string | null;
  passwordChangedAt: string | null;
  statusChangedAt: string;
  security: SecurityDetail;
}

export interface SecurityHistoryItem {
  id: number;
  actorUserId: number | null;
  module: string;
  eventType: string;
  outcome: string;
  reason: string | null;
  createdAt: string;
}

export type UserPage = Page<UserSummary>;
export type SecurityHistoryPage = Page<SecurityHistoryItem>;

export type UserSortField = 'name' | 'username' | 'createdAt';
export type SortDirection = 'asc' | 'desc';

export interface UserQuery {
  keyword: string;
  role: UserRole | '';
  status: UserStatus | '';
  locked: boolean | null;
  page: number;
  size: number;
  sort: `${UserSortField},${SortDirection}`;
}

export interface ProfileUpdate {
  firstName: string;
  lastName: string;
}

export interface ConfirmedAction {
  reason: string;
  confirmed: boolean;
}

export interface EmailUpdate extends ConfirmedAction {
  email: string;
}

export interface StatusUpdate extends ConfirmedAction {
  status: UserStatus;
}

export const USER_STATUS_LABELS: Record<UserStatus, string> = {
  ACTIVE: 'ใช้งาน',
  PENDING_ACTIVATION: 'รอเปิดใช้งาน',
  SUSPENDED: 'ระงับการใช้งาน',
  INACTIVE: 'ปิดใช้งาน',
};
