import { inject, Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';

import { API_CONFIG } from '../../../core/config/api.config';
import { StatusChangePayload } from '../../location-management/models/location.models';

import {
  MeetingRoom,
  RoomQuery,
  RoomPageResponse,
  CreateRoomPayload,
  UpdateRoomPayload,
  RelocateRoomPayload,
  RoomImageResponse,
} from '../models/room.models';

@Injectable({ providedIn: 'root' })
export class RoomApiService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${API_CONFIG.baseUrl}/admin/rooms`;
  private readonly options = { withCredentials: true };

  getRooms(query: RoomQuery = {}) {
    let params = new HttpParams()
      .set('page', query.page ?? 0)
      .set('size', query.size ?? 10);

    if (query.q?.trim()) {
      params = params.set('q', query.q.trim());
    }

    if (query.buildingId !== undefined) {
      params = params.set('buildingId', query.buildingId);
    }

    if (query.floorId !== undefined) {
      params = params.set('floorId', query.floorId);
    }

    if (query.status) {
      params = params.set('status', query.status);
    }

    if (query.minCapacity !== undefined) {
      params = params.set('minCapacity', query.minCapacity);
    }

    if (query.equipmentId !== undefined) {
      params = params.set('equipmentId', query.equipmentId);
    }

    return this.http.get<RoomPageResponse>(this.baseUrl, {
      ...this.options,
      params,
    });
  }

  getRoom(id: number) {
    return this.http.get<MeetingRoom>(
      `${this.baseUrl}/${id}`, this.options
    );
  }

  createRoom(payload: CreateRoomPayload) {
    return this.http.post<MeetingRoom>(
      this.baseUrl, payload, this.options
    );
  }

  updateRoom(id: number, payload: UpdateRoomPayload) {
    return this.http.patch<MeetingRoom>(
      `${this.baseUrl}/${id}`, payload, this.options
    );
  }

  changeRoomStatus(id: number, payload: StatusChangePayload) {
    return this.http.patch<MeetingRoom>(
      `${this.baseUrl}/${id}/status`, payload, this.options
    );
  }

  relocateRoom(id: number, payload: RelocateRoomPayload) {
    return this.http.post<MeetingRoom>(
      `${this.baseUrl}/${id}/relocate`, payload, this.options
    );
  }

  getAdminRoomImage(id: number) {
    return this.http.get(`${this.baseUrl}/${id}/image`, {
      ...this.options,
      responseType: 'blob',
      observe: 'response',
    });
  }

  getRoomImage(id: number) {
    return this.http.get(
      `${API_CONFIG.baseUrl}/rooms/${id}/image`,
      {
        ...this.options,
        responseType: 'blob',
        observe: 'response',
      }
    );
  }

  uploadRoomImage(id: number, file: File) {
    return this.http.put<RoomImageResponse>(
      `${this.baseUrl}/${id}/image`,
      file,
      {
        ...this.options,
        headers: { 'Content-Type': file.type },
      }
    );
  }

  removeRoomImage(id: number) {
    return this.http.delete<RoomImageResponse>(
      `${this.baseUrl}/${id}/image`, this.options
    );
  }
}
