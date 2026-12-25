import { inject, Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';

import { API_CONFIG } from '../../../core/config/api.config';
import {
  Building,
  BuildingPayload,
  Floor,
  FloorPayload,
  LocationStatus,
  StatusChangePayload,
} from '../models/location.models';

@Injectable({ providedIn: 'root' })
export class LocationApiService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${API_CONFIG.baseUrl}/admin`;
  private readonly options = { withCredentials: true };

  getBuildings(query = '', status: LocationStatus | '' = '') {
    let params = new HttpParams();
    if (query.trim()) params = params.set('q', query.trim());
    if (status) params = params.set('status', status);
    return this.http.get<Building[]>(`${this.baseUrl}/buildings`, {
      ...this.options,
      params,
    });
  }

  getBuilding(id: number) {
    return this.http.get<Building>(`${this.baseUrl}/buildings/${id}`, this.options);
  }

  createBuilding(payload: BuildingPayload) {
    return this.http.post<Building>(`${this.baseUrl}/buildings`, payload, this.options);
  }

  updateBuilding(id: number, payload: BuildingPayload) {
    return this.http.patch<Building>(`${this.baseUrl}/buildings/${id}`, payload, this.options);
  }

  changeBuildingStatus(id: number, payload: StatusChangePayload) {
    return this.http.patch<Building>(
      `${this.baseUrl}/buildings/${id}/status`,
      payload,
      this.options,
    );
  }

  getFloors(buildingId: number, query = '', status: LocationStatus | '' = '') {
    let params = new HttpParams();
    if (query.trim()) params = params.set('q', query.trim());
    if (status) params = params.set('status', status);
    return this.http.get<Floor[]>(`${this.baseUrl}/buildings/${buildingId}/floors`, {
      ...this.options,
      params,
    });
  }

  createFloor(buildingId: number, payload: FloorPayload) {
    return this.http.post<Floor>(
      `${this.baseUrl}/buildings/${buildingId}/floors`,
      payload,
      this.options,
    );
  }

  updateFloor(id: number, payload: FloorPayload) {
    return this.http.patch<Floor>(`${this.baseUrl}/floors/${id}`, payload, this.options);
  }

  changeFloorStatus(id: number, payload: StatusChangePayload) {
    return this.http.patch<Floor>(
      `${this.baseUrl}/floors/${id}/status`,
      payload,
      this.options,
    );
  }
}
