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
import { finalize, Subject, switchMap, catchError, EMPTY, expand, reduce } from 'rxjs';

import { RoomApiService } from '../../services/room-api.service';
import { EquipmentApiService } from '../../services/equipment-api.service';
import { LocationApiService } from '../../../location-management/services/location-api.service';

import {
  Building,
  Floor,
  LocationStatus,
} from '../../../location-management/models/location.models';

import {
  MeetingRoom,
  RoomQuery,
  PageSize,
  RoomErrorBody,
} from '../../models/room.models';

import { Equipment } from '../../models/equipment.models';
import { getAuthErrorMessage } from '../../../../core/auth/auth-error';
import { validManagementText } from '../../../../core/auth/management-text';

@Component({
  selector: 'app-room-list',
  imports: [FormsModule, RouterLink],
  templateUrl: './room-list.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RoomList {
  private readonly api = inject(RoomApiService);
  private readonly locations = inject(LocationApiService);
  private readonly equipmentApi = inject(EquipmentApiService);
  private readonly destroy = inject(DestroyRef);

  private readonly requests = new Subject<RoomQuery>();
  private readonly floorRequests = new Subject<number | null>();
  private readonly formFloorRequests = new Subject<number | null>();
  private searchTimer?: ReturnType<typeof setTimeout>;

  readonly rooms = signal<MeetingRoom[]>([]);
  readonly buildings = signal<Building[]>([]);
  readonly floors = signal<Floor[]>([]);
  readonly equipment = signal<Equipment[]>([]);
  readonly formFloors = signal<Floor[]>([]);

  readonly loading = signal(false);
  readonly saving = signal(false);
  readonly error = signal('');
  readonly lookupError = signal('');
  readonly success = signal('');

  readonly search = signal('');
  readonly buildingFilter = signal<number | null>(null);
  readonly floorFilter = signal<number | null>(null);
  readonly statusFilter = signal<LocationStatus | ''>('');
  readonly capacityFilter = signal<number | null>(null);
  readonly equipmentFilter = signal<number | null>(null);

  readonly page = signal(0);
  readonly size = signal<PageSize>(10);
  readonly totalElements = signal(0);
  readonly totalPages = signal(0);
  readonly pageSizes: PageSize[] = [10, 25, 50, 100];

  readonly formOpen = signal(false);
  readonly editingId = signal<number | null>(null);
  readonly buildingId = signal<number | null>(null);
  readonly floorId = signal<number | null>(null);
  readonly code = signal('');
  readonly name = signal('');
  readonly capacity = signal<number | null>(1);
  readonly description = signal('');
  readonly displayOrder = signal<number | null>(0);
  readonly formError = signal('');

  readonly statusTarget = signal<MeetingRoom | null>(null);
  readonly nextStatus = signal<LocationStatus>('INACTIVE');
  readonly reason = signal('');
  readonly confirmed = signal(false);
  readonly statusError = signal('');

  constructor() {
    this.requests.pipe(
      switchMap(query => {
        this.loading.set(true);
        this.error.set('');
        return this.api.getRooms(query).pipe(
          catchError(err => {
            this.rooms.set([]);
            this.error.set(this.mapError(err));
            return EMPTY;
          }),
          finalize(() => this.loading.set(false)),
        );
      }),
      takeUntilDestroyed(this.destroy),
    ).subscribe(result => {
      this.rooms.set(result.content);
      this.totalElements.set(result.totalElements);
      this.totalPages.set(result.totalPages);
      this.page.set(result.page);
    });

    this.floorRequests.pipe(
      switchMap(id => id === null ? EMPTY :
        this.locations.getFloors(id).pipe(
          catchError(err => {
            this.lookupError.set(getAuthErrorMessage(err));
            return EMPTY;
          }),
        )),
      takeUntilDestroyed(this.destroy),
    ).subscribe(items => this.floors.set(items));

    this.formFloorRequests.pipe(
      switchMap(id => id === null ? EMPTY :
        this.locations.getFloors(id).pipe(
          catchError(err => {
            this.formError.set(getAuthErrorMessage(err));
            return EMPTY;
          }),
        )),
      takeUntilDestroyed(this.destroy),
    ).subscribe(items => this.formFloors.set(items));

    this.destroy.onDestroy(() => clearTimeout(this.searchTimer));

    this.loadLookups();
    this.load();
  }

  loadLookups(): void {
    this.lookupError.set('');

    this.locations.getBuildings().pipe(
      takeUntilDestroyed(this.destroy),
    ).subscribe({
      next: items => this.buildings.set(items),
      error: err => this.lookupError.set(getAuthErrorMessage(err)),
    });

    this.equipmentApi.getEquipment({ page: 0, size: 100 }).pipe(
      expand(result =>
        result.page + 1 < result.totalPages
          ? this.equipmentApi.getEquipment({
              page: result.page + 1,
              size: 100,
            })
          : EMPTY,
      ),
      reduce((items: Equipment[], result) =>
        [...items, ...result.content], [] as Equipment[]),
      takeUntilDestroyed(this.destroy),
    ).subscribe({
      next: items => this.equipment.set(items),
      error: err => this.lookupError.set(getAuthErrorMessage(err)),
    });
  }

  load(resetPage = false): void {
    clearTimeout(this.searchTimer);

    if (resetPage) this.page.set(0);

    const minCapacity = this.capacityFilter();

    if (minCapacity !== null &&
        (!Number.isInteger(minCapacity) || minCapacity < 1)) {
      this.error.set('ความจุขั้นต่ำต้องเป็นจำนวนเต็มตั้งแต่ 1 ขึ้นไป');
      return;
    }

    this.requests.next({
      q: this.search().trim(),
      buildingId: this.buildingFilter() ?? undefined,
      floorId: this.floorFilter() ?? undefined,
      status: this.statusFilter() || undefined,
      minCapacity: minCapacity ?? undefined,
      equipmentId: this.equipmentFilter() ?? undefined,
      page: this.page(),
      size: this.size(),
    });
  }

  onSearch(value: string): void {
    this.search.set(value);
    clearTimeout(this.searchTimer);
    this.searchTimer = setTimeout(() => this.load(true), 300);
  }

  changeBuildingFilter(id: number | null): void {
    this.buildingFilter.set(id);
    this.floorFilter.set(null);
    this.floors.set([]);
    this.floorRequests.next(id);
    this.load(true);
  }

  clearFilters(): void {
    this.search.set('');
    this.buildingFilter.set(null);
    this.floorFilter.set(null);
    this.floors.set([]);
    this.floorRequests.next(null);
    this.statusFilter.set('');
    this.capacityFilter.set(null);
    this.equipmentFilter.set(null);
    this.load(true);
  }

  changePage(page: number): void {
    if (page < 0 || page >= this.totalPages() || this.loading()) return;
    this.page.set(page);
    this.load();
  }

  changePageSize(size: PageSize): void {
    this.size.set(size);
    this.load(true);
  }

  openCreate(): void {
    if (this.saving()) return;
    this.editingId.set(null);
    this.buildingId.set(null);
    this.floorId.set(null);
    this.formFloors.set([]);
    this.formFloorRequests.next(null);
    this.code.set('');
    this.name.set('');
    this.capacity.set(1);
    this.description.set('');
    this.displayOrder.set(0);
    this.formError.set('');
    this.formOpen.set(true);
  }

  openEdit(room: MeetingRoom): void {
    if (this.saving()) return;
    this.editingId.set(room.id);
    this.buildingId.set(room.buildingId);
    this.floorId.set(room.floorId);
    this.code.set(room.code);
    this.name.set(room.name);
    this.capacity.set(room.capacity);
    this.description.set(room.description ?? '');
    this.displayOrder.set(room.displayOrder);
    this.formError.set('');
    this.formOpen.set(true);
  }

  changeFormBuilding(id: number | null): void {
    this.buildingId.set(id);
    this.floorId.set(null);
    this.formFloors.set([]);
    this.formFloorRequests.next(id);
  }

  closeForm(): void {
    if (this.saving()) return;
    this.formOpen.set(false);
    this.formFloorRequests.next(null);
  }

  saveRoom(): void {
    if (this.saving()) return;

    const code = this.code().trim();
    const name = this.name().trim();
    const capacity = this.capacity();
    const displayOrder = this.displayOrder();
    const buildingId = this.buildingId();
    const floorId = this.floorId();
    const id = this.editingId();

    if (!/^[A-Za-z0-9_-]{1,50}$/.test(code) ||
        !validManagementText(name, 1, 150) ||
        capacity === null ||
        !Number.isInteger(capacity) ||
        capacity < 1 ||
        capacity > 2147483647 ||
        displayOrder === null ||
        !Number.isInteger(displayOrder) ||
        displayOrder < 0 ||
        displayOrder > 2147483647) {
      this.formError.set('กรุณาตรวจสอบรหัส ชื่อ ความจุ และลำดับการแสดงผล');
      return;
    }

    const payload = {
      code: code.toUpperCase(),
      name,
      capacity,
      description: this.description().trim() || null,
      displayOrder,
    };

    if (id === null &&
        (buildingId === null || floorId === null ||
         !this.formFloors().some(f =>
           f.id === floorId && f.buildingId === buildingId))) {
      this.formError.set('กรุณาเลือกอาคารและชั้นให้ถูกต้อง');
      return;
    }

    this.saving.set(true);
    this.formError.set('');
    this.success.set('');

    const request = id === null
      ? this.api.createRoom({
          ...payload,
          buildingId: buildingId!,
          floorId: floorId!,
        })
      : this.api.updateRoom(id, payload);

    request.pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: () => {
        this.formOpen.set(false);
        this.success.set(id === null
          ? 'เพิ่มห้องประชุมสำเร็จ ห้องอยู่ในสถานะปิดใช้งาน'
          : 'แก้ไขข้อมูลห้องประชุมสำเร็จ');
        this.load(true);
      },
      error: err => {
        this.formError.set(this.mapError(err));

        if (!err.status || err.status >= 500) {
          this.formOpen.set(false);
          this.load();
          this.error.set(
            'ไม่สามารถยืนยันผลการบันทึกได้ กรุณาตรวจสอบรายการล่าสุด'
          );
        }
      },
    });
  }

  openStatusModal(room: MeetingRoom): void {
    if (this.saving()) return;
    this.statusTarget.set(room);
    this.nextStatus.set(room.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE');
    this.reason.set('');
    this.confirmed.set(false);
    this.statusError.set('');
  }

  closeStatusModal(): void {
    if (!this.saving()) this.statusTarget.set(null);
  }

  submitStatus(): void {
    const target = this.statusTarget();
    if (!target || this.saving()) return;

    const reason = this.reason().trim();

    if (!this.confirmed() || !validManagementText(reason, 5, 500)) {
      this.statusError.set('กรุณายืนยันและระบุเหตุผล 5–500 ตัวอักษร');
      return;
    }

    this.saving.set(true);
    this.statusError.set('');
    this.success.set('');

    this.api.changeRoomStatus(target.id, {
      status: this.nextStatus(),
      reason,
      confirmed: true,
    }).pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: () => {
        this.statusTarget.set(null);
        this.success.set('เปลี่ยนสถานะห้องประชุมสำเร็จ');
        this.load(true);
      },
      error: err => {
        this.statusError.set(this.mapError(err));

        if (!err.status || err.status >= 500) {
          this.statusTarget.set(null);
          this.load();
          this.error.set(
            'ไม่สามารถยืนยันผลการเปลี่ยนสถานะได้ กรุณาตรวจสอบข้อมูลล่าสุด'
          );
        }
      },
    });
  }

  statusLabel(status: LocationStatus): string {
    return status === 'ACTIVE' ? 'เปิดใช้งาน' : 'ปิดใช้งาน';
  }

  private mapError(err: HttpErrorResponse): string {
    const body = err.error as RoomErrorBody | null;

    if (err.status === 409) {
      if (typeof body?.activeBookingCount === 'number') {
        return `ไม่สามารถดำเนินการได้ เนื่องจากกระทบรายการจอง ${body.activeBookingCount} รายการ`;
      }

      return 'ไม่สามารถดำเนินการได้ กรุณาตรวจสอบรหัสห้อง สถานะอาคารและชั้น เวลาเปิดบริการ และเงื่อนไขของห้องประชุม';
    }

    if (err.status === 400) {
      return 'ข้อมูลไม่ถูกต้อง กรุณาตรวจสอบข้อมูลอีกครั้ง';
    }

    if (err.status === 404) {
      return 'ไม่พบข้อมูลที่ต้องการ';
    }

    return getAuthErrorMessage(err);
  }
}
