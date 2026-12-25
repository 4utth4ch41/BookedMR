import { inject, Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';

import { API_CONFIG } from '../../../core/config/api.config';
import { StatusChangePayload } from '../../location-management/models/location.models';

import {
  Equipment,
  EquipmentPayload,
  EquipmentQuery,
  EquipmentPageResponse,
  RoomEquipment,
  AssignEquipmentPayload,
} from '../models/equipment.models';

@Injectable({ providedIn: 'root' })
export class EquipmentApiService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${API_CONFIG.baseUrl}/admin`;
  private readonly options = { withCredentials: true };

  getEquipment(query: EquipmentQuery = {}) {
    let params = new HttpParams()
      .set('page', query.page ?? 0)
      .set('size', query.size ?? 10);

    if (query.q?.trim()) {
      params = params.set('q', query.q.trim());
    }

    if (query.status) {
      params = params.set('status', query.status);
    }

    return this.http.get<EquipmentPageResponse>(
      `${this.baseUrl}/equipment`,
      { ...this.options, params }
    );
  }

  createEquipment(payload: EquipmentPayload) {
    return this.http.post<Equipment>(
      `${this.baseUrl}/equipment`, payload, this.options
    );
  }

  updateEquipment(id: number, payload: EquipmentPayload) {
    return this.http.patch<Equipment>(
      `${this.baseUrl}/equipment/${id}`, payload, this.options
    );
  }

  changeEquipmentStatus(id: number, payload: StatusChangePayload) {
    return this.http.patch<Equipment>(
      `${this.baseUrl}/equipment/${id}/status`,
      payload,
      this.options
    );
  }

  getRoomEquipment(roomId: number) {
    return this.http.get<RoomEquipment[]>(
      `${this.baseUrl}/rooms/${roomId}/equipment`,
      this.options
    );
  }

  assignEquipment(
    roomId: number,
    equipmentId: number,
    payload: AssignEquipmentPayload
  ) {
    return this.http.put<RoomEquipment>(
      `${this.baseUrl}/rooms/${roomId}/equipment/${equipmentId}`,
      payload,
      this.options
    );
  }

  removeEquipment(roomId: number, equipmentId: number) {
    return this.http.delete<void>(
      `${this.baseUrl}/rooms/${roomId}/equipment/${equipmentId}`,
      this.options
    );
  }
}
