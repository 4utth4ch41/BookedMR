import { LocationStatus } from '../../location-management/models/location.models';
import { PageResponse, PageSize } from './room.models';

export interface Equipment {
  id: number;
  code: string;
  name: string;
  description: string | null;
  status: LocationStatus;
  assignedRoomCount: number;
  createdAt: string;
  updatedAt: string;
}

export interface EquipmentPayload {
  code: string;
  name: string;
  description: string | null;
}

export interface EquipmentQuery {
  q?: string;
  status?: LocationStatus;
  page?: number;
  size?: PageSize;
}

export interface RoomEquipment {
  roomId: number;
  equipmentId: number;
  code: string;
  name: string;
  quantity: number;
  status: LocationStatus;
  createdAt: string;
  updatedAt: string;
}

export interface AssignEquipmentPayload {
  quantity: number;
}

export type EquipmentPageResponse = PageResponse<Equipment>;
