import { AvatarService } from '../../services/avatar.service';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  inject,
  signal,
} from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';

import { UserApiService } from '../../services/user-api.service';
import { UserProfile } from '../../models/user.models';
import { getAuthErrorMessage } from '../../../../core/auth/auth-error';
import { validManagementText } from '../../../../core/auth/management-text';

@Component({
  selector: 'app-my-profile',
  imports: [DatePipe, FormsModule, RouterLink],
  templateUrl: './my-profile.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MyProfile {
  private readonly api = inject(UserApiService);
  private readonly destroy = inject(DestroyRef);

  readonly avatar = inject(AvatarService);
  readonly preview = signal('');
  readonly confirming = signal(false);
  private selected?: File;

  readonly profile = signal<UserProfile | null>(null);
  readonly loading = signal(false);
  readonly saving = signal(false);
  readonly editing = signal(false);
  readonly error = signal('');
  readonly success = signal('');

  readonly firstName = signal('');
  readonly lastName = signal('');

  constructor() {
    this.destroy.onDestroy(() => this.cancelPreview());
    this.load();
  }

  load(): void {
    if (this.loading() || this.saving()) return;

    this.loading.set(true);
    this.error.set('');
    this.profile.set(null);
    this.editing.set(false);

    this.api.getMe().pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => this.loading.set(false)),
    ).subscribe({
      next: profile => this.applyProfile(profile),
      error: error => this.error.set(
        getAuthErrorMessage(error)
      ),
    });
  }

  private applyProfile(profile: UserProfile): void {
    this.avatar.initials.set(Array.from(profile.firstName)[0] + Array.from(profile.lastName)[0]);
    this.profile.set(profile);
    this.firstName.set(profile.firstName);
    this.lastName.set(profile.lastName);
  }

  startEdit(): void {
    if (!this.profile() || this.saving()) return;

    this.error.set('');
    this.success.set('');
    this.cancelPreview();
    this.confirming.set(false);
    this.editing.set(true);
  }

  cancel(): void {
    if (this.saving()) return;

    const profile = this.profile();
    if (profile) this.applyProfile(profile);

    this.editing.set(false);
    this.error.set('');
  }

  save(): void {
    const profile = this.profile();

    if (!profile || !this.editing() ||
        this.saving() || this.loading()) return;

    this.error.set('');
    this.success.set('');

    const firstName = this.firstName().trim();
    const lastName = this.lastName().trim();

    if (!validManagementText(firstName, 1, 100) ||
        !validManagementText(lastName, 1, 100)) {
      this.error.set('กรุณากรอกชื่อและนามสกุลให้ถูกต้อง');
      return;
    }

    if (firstName === profile.firstName &&
        lastName === profile.lastName) {
      this.editing.set(false);
      return;
    }

    this.saving.set(true);

    this.api.updateMe({ firstName, lastName }).pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: updated => {
        this.applyProfile(updated);
        this.editing.set(false);
        this.success.set('บันทึกข้อมูลส่วนตัวสำเร็จ');
      },
      error: error => {
        this.error.set(getAuthErrorMessage(error));

        if (!error.status || error.status >= 500) {
          this.editing.set(false);
          this.profile.set(null);
          this.error.set(
            'ไม่สามารถยืนยันผลการบันทึกได้ กรุณาโหลดข้อมูลใหม่ก่อนดำเนินการอีกครั้ง'
          );
        }
      },
    });
  }

  choose(input: HTMLInputElement) {
    const file = input.files?.[0];
    input.value = '';
    if (!file || this.avatar.busy()) return;
    this.cancelPreview();
    this.confirming.set(false);
    this.avatar.error.set('');
    this.avatar.success.set('');
    if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type) ||
        !file.size || file.size > 5 * 1024 * 1024) {
      this.avatar.error.set('กรุณาเลือกภาพ JPEG, PNG หรือ WebP ขนาดไม่เกิน 5 MB');
      return;
    }
    this.selected = file;
    this.preview.set(URL.createObjectURL(file));
  }

  cancelPreview() {
    if (this.preview()) URL.revokeObjectURL(this.preview());
    this.preview.set('');
    this.selected = undefined;
  }

  upload() {
    if (!this.selected || this.avatar.busy()) return;
    this.avatar.upload(this.selected);
    this.cancelPreview();
  }

  remove() {
    if (!this.confirming() || this.avatar.busy()) return;
    this.confirming.set(false);
    this.avatar.remove();
  }
}
