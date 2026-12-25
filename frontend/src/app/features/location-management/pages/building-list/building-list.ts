import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  inject,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';

import { LocationApiService } from '../../services/location-api.service';
import { Building, LocationErrorBody, LocationStatus } from '../../models/location.models';
import { getAuthErrorMessage } from '../../../../core/auth/auth-error';

@Component({
  selector: 'app-building-list',
  imports: [FormsModule, RouterLink],
  templateUrl: './building-list.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BuildingList {
  private readonly api = inject(LocationApiService);
  private readonly destroy = inject(DestroyRef);

  readonly buildings = signal<Building[]>([]);
  readonly loading = signal(false);
  readonly saving = signal(false);
  readonly error = signal('');
  readonly success = signal('');

  readonly search = signal('');
  readonly statusFilter = signal<LocationStatus | ''>('');

  readonly formOpen = signal(false);
  readonly editingId = signal<number | null>(null);
  readonly code = signal('');
  readonly name = signal('');
  readonly description = signal('');
  readonly displayOrder = signal(0);
  readonly formError = signal('');

  readonly statusTarget = signal<Building | null>(null);
  readonly nextStatus = signal<LocationStatus>('INACTIVE');
  readonly reason = signal('');
  readonly confirmed = signal(false);
  readonly statusError = signal('');

  constructor() {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.error.set('');
    this.api.getBuildings(this.search(), this.statusFilter()).pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => this.loading.set(false)),
    ).subscribe({
      next: items => this.buildings.set(items),
      error: err => this.error.set(getAuthErrorMessage(err)),
    });
  }

  openCreate(): void {
    this.editingId.set(null);
    this.code.set('');
    this.name.set('');
    this.description.set('');
    this.displayOrder.set(0);
    this.formError.set('');
    this.formOpen.set(true);
  }

  openEdit(building: Building): void {
    this.editingId.set(building.id);
    this.code.set(building.code);
    this.name.set(building.name);
    this.description.set(building.description ?? '');
    this.displayOrder.set(building.displayOrder);
    this.formError.set('');
    this.formOpen.set(true);
  }

  closeForm(): void {
    if (this.saving()) return;
    this.formOpen.set(false);
    this.formError.set('');
  }

  saveBuilding(): void {
    if (this.saving()) return;
    const payload = {
      code: this.code().trim(),
      name: this.name().trim(),
      description: this.description().trim() || null,
      displayOrder: Number(this.displayOrder()),
    };
    if (!payload.code || !payload.name || Number.isNaN(payload.displayOrder) || payload.displayOrder < 0) {
      this.formError.set('กรุณากรอกรหัสอาคาร ชื่ออาคาร และลำดับการแสดงผลให้ถูกต้อง');
      return;
    }

    this.saving.set(true);
    this.formError.set('');
    this.success.set('');
    const id = this.editingId();
    const request = id === null
      ? this.api.createBuilding(payload)
      : this.api.updateBuilding(id, payload);

    request.pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: () => {
        this.formOpen.set(false);
        this.success.set(id === null ? 'เพิ่มอาคารสำเร็จ' : 'แก้ไขข้อมูลอาคารสำเร็จ');
        this.load();
      },
      error: (err: HttpErrorResponse) => this.formError.set(this.mapError(err)),
    });
  }

  openStatusModal(building: Building): void {
    this.statusTarget.set(building);
    this.nextStatus.set(building.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE');
    this.reason.set('');
    this.confirmed.set(false);
    this.statusError.set('');
  }

  closeStatusModal(): void {
    if (this.saving()) return;
    this.statusTarget.set(null);
    this.statusError.set('');
  }

  submitStatus(): void {
    const target = this.statusTarget();
    if (!target || this.saving()) return;
    const trimmedReason = this.reason().trim();
    if (!this.confirmed() || trimmedReason.length < 5 || trimmedReason.length > 500) {
      this.statusError.set('กรุณายืนยันและระบุเหตุผลความยาว 5–500 ตัวอักษร');
      return;
    }

    this.saving.set(true);
    this.statusError.set('');
    this.success.set('');
    this.api.changeBuildingStatus(target.id, {
      status: this.nextStatus(),
      reason: trimmedReason,
      confirmed: true,
    }).pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: () => {
        this.statusTarget.set(null);
        this.success.set(
          this.nextStatus() === 'ACTIVE' ? 'เปิดใช้งานอาคารสำเร็จ' : 'ปิดใช้งานอาคารสำเร็จ',
        );
        this.load();
      },
      error: (err: HttpErrorResponse) => this.statusError.set(this.mapError(err)),
    });
  }

  private mapError(err: HttpErrorResponse): string {
    const body = err.error as LocationErrorBody | null;
    if (err.status === 409) {
      if (body?.errorCode === 'BUILDING_CODE_CONFLICT') {
        return 'รหัสอาคารนี้ถูกใช้งานแล้ว (รวมถึงรายการที่ปิดใช้งาน)';
      }
      if (body?.errorCode === 'LOCATION_HAS_ACTIVE_BOOKINGS') {
        return `ไม่สามารถปิดใช้งานได้ เนื่องจากมีการจองที่กำลังดำเนินอยู่หรือในอนาคต ${body.activeBookingCount ?? 0} รายการ`;
      }
    }
    if (err.status === 400) {
      return 'ข้อมูลไม่ถูกต้อง กรุณาตรวจสอบรหัสอาคาร (A-Z, 0-9, -, _) ชื่อ และเหตุผล';
    }
    return getAuthErrorMessage(err);
  }
}
