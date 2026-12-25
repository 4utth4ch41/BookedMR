import {
  Component, ChangeDetectionStrategy, DestroyRef, inject, signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subject, switchMap, catchError, EMPTY, finalize } from 'rxjs';

import { EquipmentApiService } from '../../services/equipment-api.service';
import { Equipment, EquipmentQuery } from '../../models/equipment.models';
import { PageSize } from '../../models/room.models';
import { LocationStatus } from '../../../location-management/models/location.models';
import { getAuthErrorMessage } from '../../../../core/auth/auth-error';
import { validManagementText } from '../../../../core/auth/management-text';

@Component({
  selector: 'app-equipment-list',
  imports: [FormsModule, RouterLink],
  templateUrl: './equipment-list.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EquipmentList {
  private readonly api = inject(EquipmentApiService);
  private readonly destroy = inject(DestroyRef);
  private readonly requests = new Subject<EquipmentQuery>();
  private timer?: ReturnType<typeof setTimeout>;

  readonly items = signal<Equipment[]>([]);
  readonly loading = signal(false);
  readonly saving = signal(false);
  readonly error = signal('');
  readonly success = signal('');
  readonly search = signal('');
  readonly status = signal<LocationStatus | ''>('');
  readonly page = signal(0);
  readonly size = signal<PageSize>(10);
  readonly total = signal(0);
  readonly pages = signal(0);
  readonly sizes: PageSize[] = [10, 25, 50, 100];

  readonly formOpen = signal(false);
  readonly editingId = signal<number | null>(null);
  readonly code = signal('');
  readonly name = signal('');
  readonly description = signal('');
  readonly formError = signal('');

  readonly statusTarget = signal<Equipment | null>(null);
  readonly reason = signal('');
  readonly confirmed = signal(false);

  constructor() {
    this.requests.pipe(
      switchMap(query => {
        this.loading.set(true);
        this.error.set('');
        return this.api.getEquipment(query).pipe(
          catchError(err => {
            this.items.set([]);
            this.total.set(0);
            this.pages.set(0);
            this.error.set(this.message(err));
            return EMPTY;
          }),
          finalize(() => this.loading.set(false)),
        );
      }),
      takeUntilDestroyed(this.destroy),
    ).subscribe(result => {
      this.items.set(result.content);
      this.total.set(result.totalElements);
      this.pages.set(result.totalPages);
      this.page.set(result.page);
    });

    this.destroy.onDestroy(() => clearTimeout(this.timer));
    this.load();
  }

  load(reset = false): void {
    clearTimeout(this.timer);
    if (reset) this.page.set(0);

    this.requests.next({
      q: this.search().trim(),
      status: this.status() || undefined,
      page: this.page(),
      size: this.size(),
    });
  }

  onSearch(value: string): void {
    this.search.set(value);
    clearTimeout(this.timer);
    this.timer = setTimeout(() => this.load(true), 300);
  }

  changePage(page: number): void {
    if (page < 0 || page >= this.pages() || this.loading()) return;
    this.page.set(page);
    this.load();
  }

  openForm(item?: Equipment): void {
    if (this.saving()) return;
    this.editingId.set(item?.id ?? null);
    this.code.set(item?.code ?? '');
    this.name.set(item?.name ?? '');
    this.description.set(item?.description ?? '');
    this.formError.set('');
    this.statusTarget.set(null);
    this.formOpen.set(true);
  }

  closeForm(): void {
    if (!this.saving()) this.formOpen.set(false);
  }

  save(): void {
    if (!this.formOpen() || this.saving()) return;

    const code = this.code().trim();
    const name = this.name().trim();

    if (!/^[A-Za-z0-9_-]{1,50}$/.test(code) ||
        !validManagementText(name, 1, 150)) {
      this.formError.set('กรุณาตรวจสอบรหัสและชื่ออุปกรณ์');
      return;
    }

    const payload = {
      code: code.toUpperCase(),
      name,
      description: this.description().trim() || null,
    };

    const id = this.editingId();
    this.saving.set(true);
    this.formError.set('');
    this.success.set('');

    const request = id === null
      ? this.api.createEquipment(payload)
      : this.api.updateEquipment(id, payload);

    request.pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: () => {
        this.formOpen.set(false);
        this.success.set('บันทึกข้อมูลอุปกรณ์สำเร็จ');
        this.load(true);
      },
      error: err => {
        this.formError.set(this.message(err));
        if (!err.status || err.status >= 500) {
          this.formOpen.set(false);
          this.load();
          this.error.set('ไม่สามารถยืนยันผลการบันทึกได้ กรุณาตรวจสอบรายการล่าสุด');
        }
      },
    });
  }

  openStatus(item: Equipment): void {
    if (this.saving()) return;
    this.formOpen.set(false);
    this.statusTarget.set(item);
    this.reason.set('');
    this.confirmed.set(false);
    this.formError.set('');
  }

  closeStatus(): void {
    if (!this.saving()) this.statusTarget.set(null);
  }

  saveStatus(): void {
    const item = this.statusTarget();
    const reason = this.reason().trim();

    if (!item || this.saving()) return;

    if (!this.confirmed() || !validManagementText(reason, 5, 500)) {
      this.formError.set('กรุณายืนยันและระบุเหตุผล 5–500 ตัวอักษร');
      return;
    }

    this.saving.set(true);
    this.formError.set('');
    this.success.set('');

    this.api.changeEquipmentStatus(item.id, {
      status: item.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE',
      reason,
      confirmed: true,
    }).pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: () => {
        this.statusTarget.set(null);
        this.success.set('เปลี่ยนสถานะอุปกรณ์สำเร็จ');
        this.load(true);
      },
      error: err => {
        this.formError.set(this.message(err));
        if (!err.status || err.status >= 500) {
          this.statusTarget.set(null);
          this.load();
          this.error.set('ไม่สามารถยืนยันผลได้ กรุณาตรวจสอบสถานะล่าสุด');
        }
      },
    });
  }

  private message(err: any): string {
    if (err.status === 409) return 'รหัสหรือชื่ออุปกรณ์ซ้ำ หรือข้อมูลขัดแย้งกับสถานะปัจจุบัน';
    if (err.status === 400) return 'ข้อมูลไม่ถูกต้อง กรุณาตรวจสอบอีกครั้ง';
    if (err.status === 404) return 'ไม่พบข้อมูลอุปกรณ์';
    return getAuthErrorMessage(err);
  }
}
