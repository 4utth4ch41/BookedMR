import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  inject,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';

import { LocationApiService } from '../../services/location-api.service';
import { Building, Floor, LocationErrorBody, LocationStatus } from '../../models/location.models';
import { getAuthErrorMessage } from '../../../../core/auth/auth-error';

@Component({
  selector: 'app-building-detail',
  imports: [FormsModule, RouterLink],
  templateUrl: './building-detail.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BuildingDetail {
  private readonly route = inject(ActivatedRoute);
  private readonly api = inject(LocationApiService);
  private readonly destroy = inject(DestroyRef);

  readonly buildingId = Number(this.route.snapshot.paramMap.get('id'));
  readonly building = signal<Building | null>(null);
  readonly floors = signal<Floor[]>([]);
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
  readonly displayOrder = signal(0);
  readonly formError = signal('');

  readonly statusTarget = signal<Floor | null>(null);
  readonly nextStatus = signal<LocationStatus>('INACTIVE');
  readonly reason = signal('');
  readonly confirmed = signal(false);
  readonly statusError = signal('');

  constructor() {
    this.loadAll();
  }

  loadAll(): void {
    if (!Number.isFinite(this.buildingId) || this.buildingId <= 0) {
      this.error.set('ไม่พบรหัสอาคารที่ต้องการ');
      return;
    }
    this.loading.set(true);
    this.error.set('');
    this.api.getBuilding(this.buildingId).pipe(
      takeUntilDestroyed(this.destroy),
    ).subscribe({
      next: b => {
        this.building.set(b);
        this.loadFloors();
      },
      error: err => {
        this.loading.set(false);
        this.error.set(getAuthErrorMessage(err));
      },
    });
  }

  loadFloors(): void {
    this.loading.set(true);
    this.api.getFloors(this.buildingId, this.search(), this.statusFilter()).pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => this.loading.set(false)),
    ).subscribe({
      next: items => this.floors.set(items),
      error: err => this.error.set(getAuthErrorMessage(err)),
    });
  }

  openCreate(): void {
    this.editingId.set(null);
    this.code.set('');
    this.name.set('');
    this.displayOrder.set(0);
    this.formError.set('');
    this.formOpen.set(true);
  }

  openEdit(floor: Floor): void {
    this.editingId.set(floor.id);
    this.code.set(floor.code);
    this.name.set(floor.name);
    this.displayOrder.set(floor.displayOrder);
    this.formError.set('');
    this.formOpen.set(true);
  }

  closeForm(): void {
    if (this.saving()) return;
    this.formOpen.set(false);
    this.formError.set('');
  }

  saveFloor(): void {
    if (this.saving()) return;
    const payload = {
      code: this.code().trim(),
      name: this.name().trim(),
      displayOrder: Number(this.displayOrder()),
    };
    if (!payload.code || !payload.name || Number.isNaN(payload.displayOrder) || payload.displayOrder < 0) {
      this.formError.set('กรุณากรอกรหัสชั้น ชื่อชั้น และลำดับการแสดงผลให้ถูกต้อง');
      return;
    }

    this.saving.set(true);
    this.formError.set('');
    this.success.set('');
    const id = this.editingId();
    const request = id === null
      ? this.api.createFloor(this.buildingId, payload)
      : this.api.updateFloor(id, payload);

    request.pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: () => {
        this.formOpen.set(false);
        this.success.set(id === null ? 'เพิ่มชั้นสำเร็จ' : 'แก้ไขข้อมูลชั้นสำเร็จ');
        this.loadFloors();
      },
      error: (err: HttpErrorResponse) => this.formError.set(this.mapError(err)),
    });
  }

  openStatusModal(floor: Floor): void {
    this.statusTarget.set(floor);
    this.nextStatus.set(floor.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE');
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
    this.api.changeFloorStatus(target.id, {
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
          this.nextStatus() === 'ACTIVE' ? 'เปิดใช้งานชั้นสำเร็จ' : 'ปิดใช้งานชั้นสำเร็จ',
        );
        this.loadFloors();
      },
      error: (err: HttpErrorResponse) => this.statusError.set(this.mapError(err)),
    });
  }

  private mapError(err: HttpErrorResponse): string {
    const body = err.error as LocationErrorBody | null;
    if (err.status === 409) {
      if (body?.errorCode === 'FLOOR_CODE_CONFLICT') {
        return 'รหัสชั้นนี้ถูกใช้งานแล้วในอาคารนี้ (รวมถึงรายการที่ปิดใช้งาน)';
      }
      if (body?.errorCode === 'LOCATION_HAS_ACTIVE_BOOKINGS') {
        return `ไม่สามารถปิดใช้งานได้ เนื่องจากมีการจองที่กำลังดำเนินอยู่หรือในอนาคต ${body.activeBookingCount ?? 0} รายการ`;
      }
    }
    if (err.status === 400) {
      return 'ข้อมูลไม่ถูกต้อง กรุณาตรวจสอบรหัสชั้น (A-Z, 0-9, -, _) ชื่อ และเหตุผล';
    }
    return getAuthErrorMessage(err);
  }
}
