import { DestroyRef, Injectable, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { HttpClient } from '@angular/common/http';
import { finalize, Observable } from 'rxjs';
import { API_CONFIG } from '../../../core/config/api.config';
import { getAuthErrorMessage } from '../../../core/auth/auth-error';

interface Avatar {
  initials: string;
  png: string | null;
}

// Scoped to MainLayout so the image is discarded when the authenticated layout closes.
@Injectable()
export class AvatarService {
  private readonly http = inject(HttpClient);
  private readonly destroy = inject(DestroyRef);
  private readonly url = API_CONFIG.baseUrl + '/users/me/avatar';
  readonly image = signal<string | null>(null);
  readonly initials = signal('');
  readonly busy = signal(false);
  readonly error = signal('');
  readonly success = signal('');

  constructor() {
    this.load();
  }

  load() {
    if (!this.busy()) this.run(this.http.get<Avatar>(this.url), '');
  }

  upload(file: File) {
    if (!this.busy()) this.run(this.http.put<Avatar>(this.url, file, {
      headers: { 'Content-Type': file.type },
    }), 'บันทึกรูปโปรไฟล์สำเร็จ');
  }

  remove() {
    if (!this.busy()) this.run(this.http.delete<Avatar>(this.url), 'ลบรูปโปรไฟล์สำเร็จ');
  }

  private run(request: Observable<Avatar>, message: string) {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    request.pipe(takeUntilDestroyed(this.destroy), finalize(() => this.busy.set(false))).subscribe({
      next: avatar => {
        this.image.set(avatar.png ? 'data:image/png;base64,' + avatar.png : null);
        this.initials.set(avatar.initials);
        this.success.set(message);
      },
      error: err => this.error.set([400, 413, 415].includes(err.status)
        ? 'รูปภาพไม่ถูกต้อง กรุณาเลือกไฟล์ JPEG, PNG หรือ WebP ตามขนาดที่กำหนด'
        : getAuthErrorMessage(err)),
    });
  }
}
