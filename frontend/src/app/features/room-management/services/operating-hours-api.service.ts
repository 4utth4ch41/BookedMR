import { inject, Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';

import { API_CONFIG } from '../../../core/config/api.config';

import {
  DayOfWeek,
  OperatingHours,
  OperatingHoursPayload,
} from '../models/operating-hours.models';

@Injectable({ providedIn: 'root' })
export class OperatingHoursApiService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${API_CONFIG.baseUrl}/admin`;
  private readonly options = { withCredentials: true };

  getGlobalHours() {
    return this.http.get<OperatingHours[]>(
      `${this.baseUrl}/operating-hours`, this.options
    );
  }

  updateGlobalHours(
    day: DayOfWeek,
    payload: OperatingHoursPayload
  ) {
    return this.http.put<OperatingHours>(
      `${this.baseUrl}/operating-hours/${day}`,
      payload,
      this.options
    );
  }

  getRoomHours(roomId: number) {
    return this.http.get<OperatingHours[]>(
      `${this.baseUrl}/rooms/${roomId}/operating-hours`,
      this.options
    );
  }

  updateRoomHours(
    roomId: number,
    day: DayOfWeek,
    payload: OperatingHoursPayload
  ) {
    return this.http.put<OperatingHours>(
      `${this.baseUrl}/rooms/${roomId}/operating-hours/${day}`,
      payload,
      this.options
    );
  }

  resetRoomHours(roomId: number, day: DayOfWeek) {
    return this.http.delete<OperatingHours>(
      `${this.baseUrl}/rooms/${roomId}/operating-hours/${day}`,
      this.options
    );
  }
}
