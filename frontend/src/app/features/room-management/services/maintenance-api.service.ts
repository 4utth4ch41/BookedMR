import { inject, Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';

import { API_CONFIG } from '../../../core/config/api.config';
import { PageSize } from '../models/room.models';

import {
  Maintenance,
  MaintenancePageResponse,
  MaintenancePayload,
  RevokeMaintenancePayload,
} from '../models/maintenance.models';

@Injectable({ providedIn: 'root' })
export class MaintenanceApiService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${API_CONFIG.baseUrl}/admin/rooms`;
  private readonly options = { withCredentials: true };

  getMaintenance(
    roomId: number,
    page = 0,
    size: PageSize = 10
  ) {
    const params = new HttpParams()
      .set('page', page)
      .set('size', size);

    return this.http.get<MaintenancePageResponse>(
      `${this.baseUrl}/${roomId}/maintenance`,
      { ...this.options, params }
    );
  }

  createMaintenance(
    roomId: number,
    payload: MaintenancePayload
  ) {
    return this.http.post<Maintenance>(
      `${this.baseUrl}/${roomId}/maintenance`,
      payload,
      this.options
    );
  }

  updateMaintenance(
    roomId: number,
    id: number,
    payload: MaintenancePayload
  ) {
    return this.http.patch<Maintenance>(
      `${this.baseUrl}/${roomId}/maintenance/${id}`,
      payload,
      this.options
    );
  }

  revokeMaintenance(
    roomId: number,
    id: number,
    payload: RevokeMaintenancePayload
  ) {
    return this.http.post<Maintenance>(
      `${this.baseUrl}/${roomId}/maintenance/${id}/revoke`,
      payload,
      this.options
    );
  }
}
