import {
  Component, ChangeDetectionStrategy, DestroyRef,
  inject, input, effect, signal, untracked,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize, Subscription } from 'rxjs';

import { OperatingHoursApiService } from '../../services/operating-hours-api.service';
import {
  DayOfWeek,
  OperatingHours,
  OperatingHoursPayload,
  WEEKDAYS,
} from '../../models/operating-hours.models';
import { getAuthErrorMessage } from '../../../../core/auth/auth-error';

@Component({
  selector: 'app-operating-hours-panel',
  imports: [FormsModule],
  templateUrl: './operating-hours-panel.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OperatingHoursPanel {
  readonly roomId = input<number | null>(null);

  private readonly api = inject(OperatingHoursApiService);
  private readonly destroy = inject(DestroyRef);
  private request?: Subscription;
  private generation = 0;

  readonly weekdays = WEEKDAYS;
  readonly slots = Array.from({ length: 48 }, (_, i) =>
    `${String(Math.floor(i / 2)).padStart(2, '0')}:${i % 2 ? '30' : '00'}`
  );

  readonly rows = signal<OperatingHours[]>([]);
  readonly loading = signal(false);
  readonly saving = signal(false);
  readonly error = signal('');
  readonly success = signal('');

  readonly editing = signal<DayOfWeek | null>(null);
  readonly resetting = signal<DayOfWeek | null>(null);
  readonly closed = signal(true);
  readonly openTime = signal('');
  readonly closeTime = signal('');

  constructor() {
    effect(() => {
      const id = this.roomId();
      this.generation++;
      this.saving.set(false);
      this.success.set('');
      untracked(() => this.load(id));
    });
  }

  load(id = this.roomId()): void {
    this.request?.unsubscribe();
    const generation = this.generation;

    this.loading.set(true);
    this.error.set('');
    this.rows.set([]);
    this.cancel();

    const request = id === null
      ? this.api.getGlobalHours()
      : this.api.getRoomHours(id);

    this.request = request.pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => {
        if (generation === this.generation) {
          this.loading.set(false);
        }
      }),
    ).subscribe({
      next: rows => {
        if (generation === this.generation) {
          this.rows.set(rows);
        }
      },
      error: err => {
        if (generation === this.generation) {
          this.error.set(this.message(err));
        }
      },
    });
  }

  getDay(day: DayOfWeek): OperatingHours | undefined {
    return this.rows().find(row => row.dayOfWeek === day);
  }

  edit(day: DayOfWeek): void {
    if (this.saving() || this.loading()) return;

    const row = this.getDay(day);
    this.resetting.set(null);
    this.editing.set(day);
    this.closed.set(row?.closed ?? true);
    this.openTime.set(row?.openTime?.slice(0, 5) ?? '');
    this.closeTime.set(row?.closeTime?.slice(0, 5) ?? '');
    this.error.set('');
    this.success.set('');
  }

  cancel(): void {
    this.editing.set(null);
    this.resetting.set(null);
  }

  save(): void {
    const day = this.editing();

    if (day === null || this.saving() || this.loading()) return;

    let payload: OperatingHoursPayload;

    if (this.closed()) {
      payload = {
        closed: true,
        openTime: null,
        closeTime: null,
      };
    } else {
      const open = this.openTime();
      const close = this.closeTime();

      if (!this.slots.includes(open) ||
          !this.slots.includes(close) ||
          open >= close) {
        this.error.set(
          'กรุณาเลือกเวลาเปิดและเวลาปิดให้ถูกต้อง โดยเวลาปิดต้องมากกว่าเวลาเปิด'
        );
        return;
      }

      payload = {
        closed: false,
        openTime: `${open}:00`,
        closeTime: `${close}:00`,
      };
    }

    const id = this.roomId();

    this.mutate(
      id === null
        ? this.api.updateGlobalHours(day, payload)
        : this.api.updateRoomHours(id, day, payload),
      'บันทึกเวลาให้บริการสำเร็จ',
    );
  }

  reset(day: DayOfWeek): void {
    const id = this.roomId();

    if (id === null ||
        this.saving() ||
        this.loading() ||
        this.resetting() !== day ||
        this.getDay(day)?.source !== 'ROOM_OVERRIDE') return;

    this.mutate(
      this.api.resetRoomHours(id, day),
      'กลับไปใช้เวลาให้บริการส่วนกลางสำเร็จ',
    );
  }

  private mutate(
    request: ReturnType<OperatingHoursApiService['updateGlobalHours']>,
    message: string,
  ): void {
    const generation = this.generation;

    this.saving.set(true);
    this.error.set('');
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
        this.load();
      },
      error: err => {
        if (generation !== this.generation) return;

        if (!err.status || err.status >= 500) {
          this.load();
          this.error.set(
            'ไม่สามารถยืนยันผลการบันทึกได้ กรุณาตรวจสอบข้อมูลล่าสุด'
          );
        } else {
          this.error.set(this.message(err));
        }
      },
    });
  }

  sourceLabel(row?: OperatingHours): string {
    switch (row?.source) {
      case 'GLOBAL': return 'เวลาส่วนกลาง';
      case 'ROOM_OVERRIDE': return 'เวลาเฉพาะห้อง';
      default: return 'ยังไม่ได้กำหนด';
    }
  }

  private message(err: any): string {
    if (err.status === 409) {
      const count = err.error?.activeBookingCount;

      if (typeof count === 'number' && count > 0) {
        return `ไม่สามารถเปลี่ยนเวลาได้ เนื่องจากกระทบรายการจอง ${count} รายการ`;
      }

      if (err.error?.errorCode === 'ACTIVE_ROOM_REQUIRES_OPEN_DAY') {
        return 'ห้องที่เปิดใช้งานต้องมีวันเปิดบริการอย่างน้อย 1 วันต่อสัปดาห์';
      }

      return 'ไม่สามารถเปลี่ยนเวลาได้ เนื่องจากขัดกับเงื่อนไขการให้บริการ';
    }

    if (err.status === 400) return 'วันหรือเวลาให้บริการไม่ถูกต้อง';
    if (err.status === 404) return 'ไม่พบข้อมูลห้องประชุม';

    return getAuthErrorMessage(err);
  }
}
