import { LocationStatus } from '../../location-management/models/location.models';

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export type PageSize = 10 | 25 | 50 | 100;

export interface MeetingRoom {
  id: number;
  buildingId: number;
  buildingCode: string;
  buildingName: string;
  floorId: number;
  floorCode: string;
  floorName: string;
  code: string;
  name: string;
  capacity: number;
  description: string | null;
  displayOrder: number;
  hasImage: boolean;
  status: LocationStatus;
  buildingStatus: LocationStatus;
  floorStatus: LocationStatus;
  effectiveStatus: LocationStatus;
  unavailableReason: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface RoomQuery {
  q?: string;
  buildingId?: number;
  floorId?: number;
  status?: LocationStatus;
  minCapacity?: number;
  equipmentId?: number;
  page?: number;
  size?: PageSize;
}

export interface UpdateRoomPayload {
  code: string;
  name: string;
  capacity: number;
  description: string | null;
  displayOrder: number;
}

export interface CreateRoomPayload extends UpdateRoomPayload {
  buildingId: number;
  floorId: number;
}

export interface RelocateRoomPayload {
  buildingId: number;
  floorId: number;
  reason: string;
  confirmed: true;
}

export interface RoomImageResponse {
  roomId: number;
  hasImage: boolean;
}

export interface RoomErrorBody {
  errorCode?: string;
  error?: string;
  activeBookingCount?: number | null;
}

export type RoomPageResponse = PageResponse<MeetingRoom>;
