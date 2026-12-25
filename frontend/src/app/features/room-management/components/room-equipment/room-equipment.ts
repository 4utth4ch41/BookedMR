import {
  Component, ChangeDetectionStrategy, DestroyRef,
  inject, input, effect, signal, untracked,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  EMPTY, expand, reduce, forkJoin,
  finalize, Subscription,
} from 'rxjs';

import { EquipmentApiService } from '../../services/equipment-api.service';
import { Equipment, RoomEquipment } from '../../models/equipment.models';
import { getAuthErrorMessage } from '../../../../core/auth/auth-error';

@Component({
  selector: 'app-room-equipment',
  imports: [FormsModule, RouterLink],
  templateUrl: './room-equipment.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RoomEquipmentPanel {
  readonly roomId = input.required<number>();

  private readonly api = inject(EquipmentApiService);
  private readonly destroy = inject(DestroyRef);
  private request?: Subscription;
  private generation = 0;

  readonly items = signal<RoomEquipment[]>([]);
  readonly options = signal<Equipment[]>([]);
  readonly loading = signal(false);
  readonly saving = signal(false);
  readonly error = signal('');
  readonly success = signal('');

  readonly selected = signal<number | null>(null);
  readonly quantity = signal<number | null>(1);
  readonly editing = signal<number | null>(null);
  readonly removing = signal<RoomEquipment | null>(null);

  constructor() {
    effect(() => {
      const id = this.roomId();
      this.generation++;
      this.request?.unsubscribe();
      this.saving.set(false);
      this.success.set('');
      untracked(() => this.load(id));
    });
  }

  load(id = this.roomId()): void {
    const generation = this.generation;
    this.request?.unsubscribe();
    this.loading.set(true);
    this.error.set('');
    this.items.set([]);
    this.options.set([]);
    this.cancel();

    const equipment = this.api.getEquipment({
      status: 'ACTIVE', page: 0, size: 100,
    }).pipe(
      expand(result =>
        result.page + 1 < result.totalPages
          ? this.api.getEquipment({
              status: 'ACTIVE',
              page: result.page + 1,
              size: 100,
            })
          : EMPTY,
      ),
      reduce((items: Equipment[], result) =>
        [...items, ...result.content], [] as Equipment[]),
    );

    this.request = forkJoin({
      items: this.api.getRoomEquipment(id),
      options: equipment,
    }).pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => {
        if (generation === this.generation) this.loading.set(false);
      }),
    ).subscribe({
      next: result => {
        if (generation !== this.generation) return;
        this.items.set(result.items);
        this.options.set(result.options);
      },
      error: err => {
        if (generation === this.generation) {
          this.error.set(this.message(err));
        }
      },
    });
  }

  available(): Equipment[] {
    return this.options().filter(option =>
      option.id === this.editing() ||
      !this.items().some(item => item.equipmentId === option.id)
    );
  }

  edit(item: RoomEquipment): void {
    if (this.saving() || item.status !== 'ACTIVE') return;
    this.removing.set(null);
    this.editing.set(item.equipmentId);
    this.selected.set(item.equipmentId);
    this.quantity.set(item.quantity);
    this.error.set('');
    this.success.set('');
  }

  cancel(): void {
    this.editing.set(null);
    this.selected.set(null);
    this.quantity.set(1);
    this.removing.set(null);
  }

  save(): void {
    if (this.saving() || this.loading()) return;

    const id = this.selected();
    const quantity = this.quantity();

    if (id === null ||
        !this.available().some(item => item.id === id) ||
        quantity === null ||
        !Number.isInteger(quantity) ||
        quantity < 1 || quantity > 2147483647) {
      this.error.set('กรุณาเลือกอุปกรณ์และระบุจำนวนเต็มตั้งแต่ 1 ขึ้นไป');
      return;
    }

    const generation = this.generation;
    const roomId = this.roomId();

    this.saving.set(true);
    this.error.set('');
    this.success.set('');

    this.api.assignEquipment(roomId, id, { quantity }).pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => {
        if (generation === this.generation) this.saving.set(false);
      }),
    ).subscribe({
      next: () => {
        if (generation !== this.generation) return;
        this.success.set('บันทึกอุปกรณ์ประจำห้องสำเร็จ');
        this.load(roomId);
      },
      error: err => {
        if (generation !== this.generation) return;
        if (!err.status || err.status >= 500) {
          this.load(roomId);
          this.error.set('ไม่สามารถยืนยันผลได้ กรุณาตรวจสอบรายการล่าสุด');
        } else {
          this.error.set(this.message(err));
        }
      },
    });
  }

  remove(): void {
    const item = this.removing();
    if (!item || this.saving() || this.loading()) return;

    const generation = this.generation;
    const roomId = this.roomId();

    this.saving.set(true);
    this.error.set('');
    this.success.set('');

    this.api.removeEquipment(roomId, item.equipmentId).pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => {
        if (generation === this.generation) this.saving.set(false);
      }),
    ).subscribe({
      next: () => {
        if (generation !== this.generation) return;
        this.success.set('นำอุปกรณ์ออกจากห้องสำเร็จ');
        this.load(roomId);
      },
      error: err => {
        if (generation !== this.generation) return;
        if (!err.status || err.status >= 500) {
          this.load(roomId);
          this.error.set('ไม่สามารถยืนยันผลได้ กรุณาตรวจสอบรายการล่าสุด');
        } else {
          this.error.set(this.message(err));
        }
      },
    });
  }

  private message(err: any): string {
    if (err.status === 409) return 'อุปกรณ์ไม่พร้อมใช้งานหรือข้อมูลมีการเปลี่ยนแปลง';
    if (err.status === 400) return 'ข้อมูลอุปกรณ์หรือจำนวนไม่ถูกต้อง';
    if (err.status === 404) return 'ไม่พบห้องประชุมหรืออุปกรณ์';
    return getAuthErrorMessage(err);
  }
}
