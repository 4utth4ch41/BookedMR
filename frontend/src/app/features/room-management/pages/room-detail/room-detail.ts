import { OperatingHoursPanel } from '../../components/operating-hours-panel/operating-hours-panel';
import { RoomMaintenancePanel } from '../../components/room-maintenance/room-maintenance';
import { RoomEquipmentPanel } from '../../components/room-equipment/room-equipment';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  inject,
  signal,
  computed,
  viewChild,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  Subject,
  EMPTY,
  catchError,
  finalize,
  switchMap,
  distinctUntilChanged,
  map,
  Subscription,
} from 'rxjs';

import { RoomApiService } from '../../services/room-api.service';
import { MeetingRoom } from '../../models/room.models';
import { LocationApiService } from '../../../location-management/services/location-api.service';
import {
  Building,
  Floor,
} from '../../../location-management/models/location.models';

import { getAuthErrorMessage } from '../../../../core/auth/auth-error';
import { validManagementText } from '../../../../core/auth/management-text';

type RoomTab = 'general' | 'equipment' | 'hours' | 'maintenance';

@Component({
  selector: 'app-room-detail',
  imports: [FormsModule, RouterLink, RoomEquipmentPanel, OperatingHoursPanel, RoomMaintenancePanel],
  templateUrl: './room-detail.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RoomDetail {
  private readonly api = inject(RoomApiService);
  private readonly locations = inject(LocationApiService);
  private readonly route = inject(ActivatedRoute);
  private readonly destroy = inject(DestroyRef);

  private readonly roomRequests = new Subject<number | null>();
  private readonly floorRequests = new Subject<number | null>();

  private imageRequest?: Subscription;
  private buildingRequest?: Subscription;
  private selectedFile?: File;
  private generation = 0;

  readonly roomId = signal<number | null>(null);
  readonly room = signal<MeetingRoom | null>(null);
  readonly loading = signal(false);
  readonly saving = signal(false);
  readonly error = signal('');
  readonly success = signal('');

  readonly activeTab = signal<RoomTab>('general');

  private readonly equipmentPanel = viewChild(RoomEquipmentPanel);
  private readonly hoursPanel = viewChild(OperatingHoursPanel);
  private readonly maintenancePanel = viewChild(RoomMaintenancePanel);

  readonly busy = computed(() =>
    this.saving() ||
    this.imageSaving() ||
    (this.equipmentPanel()?.saving() ?? false) ||
    (this.hoursPanel()?.saving() ?? false) ||
    (this.maintenancePanel()?.saving() ?? false)
  );


  readonly tabs: ReadonlyArray<{
    value: RoomTab;
    label: string;
  }> = [
    { value: 'general', label: 'ข้อมูลทั่วไป' },
    { value: 'equipment', label: 'อุปกรณ์' },
    { value: 'hours', label: 'เวลาเปิด–ปิด' },
    { value: 'maintenance', label: 'การปิดปรับปรุง' },
  ];

  readonly image = signal('');
  readonly preview = signal('');
  readonly imageLoading = signal(false);
  readonly imageSaving = signal(false);
  readonly imageError = signal('');
  readonly imageSuccess = signal('');
  readonly confirmingDelete = signal(false);

  readonly relocationOpen = signal(false);
  readonly buildings = signal<Building[]>([]);
  readonly floors = signal<Floor[]>([]);
  readonly lookupLoading = signal(false);
  readonly floorLoading = signal(false);
  readonly targetBuilding = signal<number | null>(null);
  readonly targetFloor = signal<number | null>(null);
  readonly reason = signal('');
  readonly confirmed = signal(false);
  readonly relocationError = signal('');

  constructor() {
    this.roomRequests.pipe(
      switchMap(id => {
        if (id === null) {
          this.loading.set(false);
          return EMPTY;
        }

        this.loading.set(true);

        return this.api.getRoom(id).pipe(
          catchError(err => {
            this.error.set(
              err.status === 404
                ? 'ไม่พบห้องประชุมที่ต้องการ'
                : getAuthErrorMessage(err)
            );
            return EMPTY;
          }),
          finalize(() => this.loading.set(false)),
        );
      }),
      takeUntilDestroyed(this.destroy),
    ).subscribe(room => {
      this.room.set(room);
      this.loadImage();
    });

    this.floorRequests.pipe(
      switchMap(id => {
        if (id === null) return EMPTY;

        this.floorLoading.set(true);

        return this.locations.getFloors(id).pipe(
          catchError(err => {
            this.relocationError.set(getAuthErrorMessage(err));
            return EMPTY;
          }),
          finalize(() => this.floorLoading.set(false)),
        );
      }),
      takeUntilDestroyed(this.destroy),
    ).subscribe(floors => this.floors.set(floors));

    this.route.paramMap.pipe(
      map(params => params.get('id')),
      distinctUntilChanged(),
      takeUntilDestroyed(this.destroy),
    ).subscribe(raw => {
      this.generation++;
      this.roomId.set(null);
      this.roomRequests.next(null);
      this.resetPage();

      const id = Number(raw);

      if (!raw || !/^[1-9][0-9]*$/.test(raw) ||
          !Number.isSafeInteger(id)) {
        this.error.set('รหัสห้องประชุมไม่ถูกต้อง');
        return;
      }

      this.roomId.set(id);
      this.roomRequests.next(id);
    });

    this.destroy.onDestroy(() => {
      this.generation++;
      this.imageRequest?.unsubscribe();
      this.buildingRequest?.unsubscribe();
      this.clearImage();
      this.cancelPreview();
    });
  }

  private resetPage(): void {
    this.imageRequest?.unsubscribe();
    this.buildingRequest?.unsubscribe();
    this.floorRequests.next(null);

    this.room.set(null);
    this.error.set('');
    this.success.set('');
    this.activeTab.set('general');

    this.clearImage();
    this.cancelPreview();

    this.imageError.set('');
    this.imageSuccess.set('');
    this.confirmingDelete.set(false);
    this.imageSaving.set(false);
    this.imageLoading.set(false);
    this.saving.set(false);

    this.relocationOpen.set(false);
    this.buildings.set([]);
    this.floors.set([]);
    this.targetBuilding.set(null);
    this.targetFloor.set(null);
    this.reason.set('');
    this.confirmed.set(false);
    this.relocationError.set('');
  }

  reload(): void {
    const id = this.roomId();

    if (id === null || this.loading() ||
        this.saving() || this.imageSaving()) return;

    this.generation++;
    this.resetPage();
    this.roomRequests.next(id);
  }

  selectTab(tab: RoomTab): void {
    if (this.busy() || tab === this.activeTab()) return;

    this.cancelPreview();
    this.confirmingDelete.set(false);
    this.closeRelocation();
    this.activeTab.set(tab);
  }

  private clearImage(): void {
    const url = this.image();
    if (url) URL.revokeObjectURL(url);
    this.image.set('');
  }

  private setImage(blob: Blob): void {
    this.clearImage();
    this.image.set(URL.createObjectURL(blob));
  }

  loadImage(): void {
    const room = this.room();
    if (!room || this.imageSaving()) return;

    this.imageRequest?.unsubscribe();
    this.clearImage();
    this.imageError.set('');

    if (!room.hasImage) return;

    const generation = this.generation;
    this.imageLoading.set(true);

    this.imageRequest = this.api.getAdminRoomImage(room.id).pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => {
        if (generation === this.generation) {
          this.imageLoading.set(false);
        }
      }),
    ).subscribe({
      next: response => {
        if (generation !== this.generation) return;

        if (response.status === 204 || !response.body) {
          this.room.update(current =>
            current ? { ...current, hasImage: false } : null
          );
          return;
        }

        if (response.body.type !== 'image/jpeg' ||
            !response.body.size) {
          this.imageError.set('ข้อมูลรูปภาพไม่ถูกต้อง');
          return;
        }

        this.setImage(response.body);
      },
      error: err => {
        if (generation === this.generation) {
          this.imageError.set(getAuthErrorMessage(err));
        }
      },
    });
  }

  chooseImage(input: HTMLInputElement): void {
    const file = input.files?.[0];
    input.value = '';

    if (!file || !this.room() ||
        this.imageSaving() || this.imageLoading() ||
        this.saving()) return;

    this.cancelPreview();
    this.confirmingDelete.set(false);
    this.imageError.set('');
    this.imageSuccess.set('');

    if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type) ||
        file.size === 0 ||
        file.size > 5 * 1024 * 1024) {
      this.imageError.set(
        'กรุณาเลือกไฟล์ JPEG, PNG หรือ WebP ขนาดไม่เกิน 5 MB'
      );
      return;
    }

    this.selectedFile = file;
    this.preview.set(URL.createObjectURL(file));
  }

  cancelPreview(): void {
    const url = this.preview();

    if (url) URL.revokeObjectURL(url);

    this.preview.set('');
    this.selectedFile = undefined;
  }

  uploadImage(): void {
    const room = this.room();
    const file = this.selectedFile;

    if (!room || !file || this.imageSaving() ||
        this.imageLoading() || this.saving()) return;

    const generation = this.generation;

    this.imageSaving.set(true);
    this.imageError.set('');
    this.imageSuccess.set('');

    this.api.uploadRoomImage(room.id, file).pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => {
        if (generation === this.generation) {
          this.imageSaving.set(false);
        }
      }),
    ).subscribe({
      next: response => {
        if (generation !== this.generation) return;

        this.room.update(current =>
          current ? { ...current, hasImage: response.hasImage } : null
        );

        this.cancelPreview();
        this.imageSaving.set(false);
        this.imageSuccess.set('บันทึกรูปภาพห้องประชุมสำเร็จ');
        this.loadImage();
      },
      error: err => {
        if (generation !== this.generation) return;

        this.imageError.set(
          [400, 413, 415].includes(err.status)
            ? 'รูปภาพไม่ถูกต้องหรือเกินขนาดที่กำหนด'
            : getAuthErrorMessage(err)
        );

        if (!err.status || err.status >= 500) {
          this.cancelPreview();
          this.imageError.set(
            'ไม่สามารถยืนยันผลการบันทึกได้ กรุณาโหลดข้อมูลห้องใหม่'
          );
        }
      },
    });
  }

  removeImage(): void {
    const room = this.room();

    if (!room?.hasImage || !this.confirmingDelete() ||
        this.imageSaving() || this.imageLoading() ||
        this.saving()) return;

    const generation = this.generation;

    this.imageSaving.set(true);
    this.imageError.set('');
    this.imageSuccess.set('');

    this.api.removeRoomImage(room.id).pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => {
        if (generation === this.generation) {
          this.imageSaving.set(false);
        }
      }),
    ).subscribe({
      next: response => {
        if (generation !== this.generation) return;

        this.clearImage();
        this.cancelPreview();
        this.confirmingDelete.set(false);

        this.room.update(current =>
          current ? { ...current, hasImage: response.hasImage } : null
        );

        this.imageSuccess.set('ลบรูปภาพห้องประชุมสำเร็จ');
      },
      error: err => {
        if (generation !== this.generation) return;

        this.confirmingDelete.set(false);
        this.imageError.set(
          !err.status || err.status >= 500
            ? 'ไม่สามารถยืนยันผลการลบได้ กรุณาโหลดข้อมูลห้องใหม่'
            : getAuthErrorMessage(err)
        );
      },
    });
  }

  openRelocation(): void {
    const room = this.room();

    if (!room || room.status !== 'INACTIVE' ||
        this.saving() || this.imageSaving()) return;

    this.relocationOpen.set(true);
    this.relocationError.set('');
    this.targetBuilding.set(null);
    this.targetFloor.set(null);
    this.reason.set('');
    this.confirmed.set(false);
    this.floors.set([]);
    this.buildings.set([]);

    this.buildingRequest?.unsubscribe();
    this.lookupLoading.set(true);

    this.buildingRequest = this.locations.getBuildings().pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => this.lookupLoading.set(false)),
    ).subscribe({
      next: items => this.buildings.set(items),
      error: err => this.relocationError.set(getAuthErrorMessage(err)),
    });
  }

  changeTargetBuilding(id: number | null): void {
    this.targetBuilding.set(id);
    this.targetFloor.set(null);
    this.floors.set([]);
    this.relocationError.set('');
    this.floorRequests.next(id);
  }

  closeRelocation(): void {
    if (this.saving()) return;

    this.buildingRequest?.unsubscribe();
    this.floorRequests.next(null);
    this.relocationOpen.set(false);
  }

  relocate(): void {
    const room = this.room();
    const buildingId = this.targetBuilding();
    const floorId = this.targetFloor();
    const reason = this.reason().trim();

    if (!room || room.status !== 'INACTIVE' ||
        this.saving() || this.imageSaving() ||
        this.lookupLoading() || this.floorLoading()) return;

    if (buildingId === null || floorId === null ||
        !this.buildings().some(b => b.id === buildingId) ||
        !this.floors().some(f =>
          f.id === floorId && f.buildingId === buildingId)) {
      this.relocationError.set('กรุณาเลือกอาคารและชั้นปลายทาง');
      return;
    }

    if (room.floorId === floorId) {
      this.relocationError.set('กรุณาเลือกตำแหน่งใหม่');
      return;
    }

    if (!this.confirmed() ||
        !validManagementText(reason, 5, 500)) {
      this.relocationError.set(
        'กรุณายืนยันและระบุเหตุผล 5–500 ตัวอักษร'
      );
      return;
    }

    const generation = this.generation;

    this.saving.set(true);
    this.relocationError.set('');
    this.success.set('');

    this.api.relocateRoom(room.id, {
      buildingId,
      floorId,
      reason,
      confirmed: true,
    }).pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => {
        if (generation === this.generation) {
          this.saving.set(false);
        }
      }),
    ).subscribe({
      next: updated => {
        if (generation !== this.generation) return;

        this.room.set(updated);
        this.relocationOpen.set(false);
        this.success.set('ย้ายตำแหน่งห้องประชุมสำเร็จ');
      },
      error: err => {
        if (generation !== this.generation) return;

        this.relocationError.set(
          err.status === 409
            ? 'ไม่สามารถย้ายห้องได้ กรุณาตรวจสอบสถานะและประวัติการจอง'
            : getAuthErrorMessage(err)
        );

        if (!err.status || err.status >= 500) {
          this.relocationOpen.set(false);
          this.error.set(
            'ไม่สามารถยืนยันผลการย้ายได้ กรุณาโหลดข้อมูลห้องใหม่'
          );
        }
      },
    });
  }
}
