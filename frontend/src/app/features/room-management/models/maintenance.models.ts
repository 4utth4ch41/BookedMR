import { PageResponse } from './room.models';

export type MaintenanceStatus =
  | 'SCHEDULED'
  | 'IN_PROGRESS'
  | 'COMPLETED'
  | 'REVOKED';

export interface Maintenance {
  id: number;
  roomId: number;
  startAt: string;
  endAt: string;
  reason: string;
  status: MaintenanceStatus;
  createdBy: number;
  createdAt: string;
  revokedBy: number | null;
  revokedAt: string | null;
}

export interface MaintenancePayload {
  startAt: string;
  endAt: string;
  reason: string;
}

export interface RevokeMaintenancePayload {
  reason: string;
  confirmed: true;
}

export type MaintenancePageResponse =
  PageResponse<Maintenance>;
