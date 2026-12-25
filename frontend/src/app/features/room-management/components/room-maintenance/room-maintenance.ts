import {
  Component, ChangeDetectionStrategy, DestroyRef,
  inject, input, effect, signal, untracked,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize, Subscription, Observable } from 'rxjs';

import { MaintenanceApiService } from '../../services/maintenance-api.service';
import {
  Maintenance,
  MaintenancePayload,
  MaintenanceStatus,
} from '../../models/maintenance.models';
import { PageSize } from '../../models/room.models';
import { getAuthErrorMessage } from '../../../../core/auth/auth-error';
import { validManagementText } from '../../../../core/auth/management-text';

@Component({
  selector: 'app-room-maintenance',
  imports: [FormsModule],
  templateUrl: './room-maintenance.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RoomMaintenancePanel {
  readonly roomId = input.required<number>();

  private readonly api = inject(MaintenanceApiService);
  private readonly destroy = inject(DestroyRef);
  private request?: Subscription;
  private generation = 0;

  readonly items = signal<Maintenance[]>([]);
  readonly loading = signal(false);
  readonly saving = signal(false);
  readonly error = signal('');
  readonly success = signal('');

  readonly page = signal(0);
  readonly size = signal<PageSize>(10);
  readonly total = signal(0);
  readonly pages = signal(0);
  readonly sizes: PageSize[] = [10, 25, 50, 100];

  readonly formOpen = signal(false);
  readonly editingId = signal<number | null>(null);
  readonly startDate = signal('');
  readonly startTime = signal('');
  readonly endDate = signal('');
  readonly endTime = signal('');
  readonly reason = signal('');

  readonly revokeTarget = signal<Maintenance | null>(null);
  readonly revokeReason = signal('');
  readonly confirmed = signal(false);
  readonly formError = signal('');

  readonly slots = Array.from({ length: 48 }, (_, i) =>
    `${String(Math.floor(i / 2)).padStart(2, '0')}:${i % 2 ? '30' : '00'}`
  );

  private readonly formatter = new Intl.DateTimeFormat('th-TH', {
    timeZone: 'Asia/Bangkok',
    dateStyle: 'medium',
    timeStyle: 'short',
    hourCycle: 'h23',
  });

  constructor() {
    effect(() => {
      const id = this.roomId();
      this.generation++;
      this.saving.set(false);
      this.success.set('');
      this.page.set(0);
      untracked(() => this.load(id));
    });
  }

  load(id = this.roomId()): void {
    const generation = this.generation;
    this.request?.unsubscribe();

    this.loading.set(true);
    this.error.set('');
    this.items.set([]);
    this.closeForms();

    this.request = this.api.getMaintenance(
      id, this.page(), this.size(),
    ).pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => {
        if (generation === this.generation) {
          this.loading.set(false);
        }
      }),
    ).subscribe({
      next: result => {
        if (generation !== this.generation) return;

        this.items.set(result.content);
        this.page.set(result.page);
        this.total.set(result.totalElements);
        this.pages.set(result.totalPages);
      },
      error: err => {
        if (generation !== this.generation) return;
        this.total.set(0);
        this.pages.set(0);
        this.error.set(this.message(err));
      },
    });
  }

  changePage(page: number): void {
    if (page < 0 || page >= this.pages() ||
        this.loading() || this.saving()) return;

    this.page.set(page);
    this.load();
  }

  closeForms(): void {
    this.formOpen.set(false);
    this.revokeTarget.set(null);
    this.formError.set('');
  }

  openForm(item?: Maintenance): void {
    if (this.saving() || this.loading() ||
        (item && item.status !== 'SCHEDULED')) return;

    this.closeForms();
    this.success.set('');
    this.editingId.set(item?.id ?? null);

    const start = item ? this.toBangkokLocal(item.startAt) : '';
    const end = item ? this.toBangkokLocal(item.endAt) : '';

    this.startDate.set(start.slice(0, 10));
    this.startTime.set(start.slice(11, 16));
    this.endDate.set(end.slice(0, 10));
    this.endTime.set(end.slice(11, 16));
    this.reason.set(item?.reason ?? '');
    this.formOpen.set(true);
  }

  private toBangkokLocal(value: string): string {
    const time = new Date(value).getTime();

    if (!Number.isFinite(time)) return '';

    return new Date(time + 7 * 60 * 60 * 1000)
      .toISOString().slice(0, 16);
  }

  private toInstant(date: string, time: string): string | null {
    if (!/^\d{4}-\d{2}-\d{2}$/.test(date) ||
        !this.slots.includes(time)) return null;

    const value = new Date(`${date}T${time}:00+07:00`);

    if (!Number.isFinite(value.getTime()) ||
        this.toBangkokLocal(value.toISOString()) !== `${date}T${time}`) {
      return null;
    }

    return value.toISOString();
  }

  save(): void {
    if (!this.formOpen() || this.saving()) return;

    const startAt = this.toInstant(this.startDate(), this.startTime());
    const endAt = this.toInstant(this.endDate(), this.endTime());
    const reason = this.reason().trim();

    if (!startAt || !endAt ||
        Date.parse(startAt) < Date.now() ||
        Date.parse(endAt) <= Date.parse(startAt)) {
      this.formError.set(
        'กรุณากำหนดช่วงเวลาในอนาคต และเวลาสิ้นสุดต้องมากกว่าเวลาเริ่มต้น'
      );
      return;
    }

    if (!validManagementText(reason, 5, 500)) {
      this.formError.set('กรุณาระบุเหตุผล 5–500 ตัวอักษร');
      return;
    }

    const payload: MaintenancePayload = { startAt, endAt, reason };
    const roomId = this.roomId();
    const id = this.editingId();

    this.mutate(
      id === null
        ? this.api.createMaintenance(roomId, payload)
        : this.api.updateMaintenance(roomId, id, payload),
      'บันทึกช่วงปิดปรับปรุงสำเร็จ',
    );
  }

  openRevoke(item: Maintenance): void {
    if (this.saving() || !this.canRevoke(item)) return;

    this.closeForms();
    this.success.set('');
    this.revokeTarget.set(item);
    this.revokeReason.set('');
    this.confirmed.set(false);
  }

  canRevoke(item: Maintenance): boolean {
    return item.status === 'SCHEDULED' ||
           item.status === 'IN_PROGRESS';
  }

  revoke(): void {
    const item = this.revokeTarget();
    const reason = this.revokeReason().trim();

    if (!item || this.saving() || !this.canRevoke(item)) return;

    if (!this.confirmed() ||
        !validManagementText(reason, 5, 500)) {
      this.formError.set('กรุณายืนยันและระบุเหตุผล 5–500 ตัวอักษร');
      return;
    }

    this.mutate(
      this.api.revokeMaintenance(this.roomId(), item.id, {
        reason,
        confirmed: true,
      }),
      'ยกเลิกช่วงปิดปรับปรุงสำเร็จ',
    );
  }

  private mutate(
    request: Observable<Maintenance>,
    message: string,
  ): void {
    const generation = this.generation;

    this.saving.set(true);
    this.formError.set('');
    this.success.set('');

    request.pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => {
        if (generation === this.generation) {
          this.saving.set(false);
        }
      }),
    ).subscribe({
      next: () => {
        if (generation !== this.generation) return;

        this.success.set(message);
        this.page.set(0);
        this.load();
      },
      error: err => {
        if (generation !== this.generation) return;

        if (!err.status || err.status >= 500) {
          this.load();
          this.error.set(
            'ไม่สามารถยืนยันผลได้ กรุณาตรวจสอบข้อมูลล่าสุด'
          );
        } else {
          this.formError.set(this.message(err));
        }
      },
    });
  }

  format(value: string): string {
    const date = new Date(value);

    return Number.isFinite(date.getTime())
      ? this.formatter.format(date)
      : '—';
  }

  statusLabel(status: MaintenanceStatus): string {
    const labels: Record<MaintenanceStatus, string> = {
      SCHEDULED: 'รอดำเนินการ',
      IN_PROGRESS: 'กำลังปิดปรับปรุง',
      COMPLETED: 'สิ้นสุดแล้ว',
      REVOKED: 'ยกเลิกแล้ว',
    };

    return labels[status];
  }

  private message(err: any): string {
    if (err.status === 409) {
      const count = err.error?.activeBookingCount;

      if (typeof count === 'number' && count > 0) {
        return `ช่วงเวลาดังกล่าวกระทบรายการจอง ${count} รายการ`;
      }

      if (err.error?.errorCode === 'MAINTENANCE_OVERLAP') {
        return 'ช่วงเวลาซ้ำซ้อนกับช่วงปิดปรับปรุงที่มีอยู่';
      }

      return 'ไม่สามารถดำเนินการได้ กรุณาตรวจสอบช่วงเวลาและสถานะล่าสุด';
    }

    if (err.status === 400) return 'ข้อมูลช่วงเวลาหรือเหตุผลไม่ถูกต้อง';
    if (err.status === 404) return 'ไม่พบข้อมูลที่ต้องการ';

    return getAuthErrorMessage(err);
  }
}
