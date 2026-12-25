export type LocationStatus = 'ACTIVE' | 'INACTIVE';

export interface Building {
  id: number;
  code: string;
  name: string;
  description: string | null;
  displayOrder: number;
  status: LocationStatus;
  effectiveStatus: LocationStatus;
  unavailableReason: string | null;
  floorCount: number;
  createdAt: string;
  updatedAt: string;
}

export interface BuildingPayload {
  code: string;
  name: string;
  description: string | null;
  displayOrder: number;
}

export interface Floor {
  id: number;
  buildingId: number;
  code: string;
  name: string;
  displayOrder: number;
  status: LocationStatus;
  buildingStatus: LocationStatus;
  effectiveStatus: LocationStatus;
  unavailableReason: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface FloorPayload {
  code: string;
  name: string;
  displayOrder: number;
}

export interface StatusChangePayload {
  status: LocationStatus;
  reason: string;
  confirmed: true;
}

export interface LocationErrorBody {
  errorCode?: string;
  activeBookingCount?: number;
}
