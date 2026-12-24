import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, ViewChild, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Observable, Subscription, finalize } from 'rxjs';
import { UserApiService } from '../../services/user-api.service';
import { UserDetail, UserStatus, SecurityHistoryPage } from '../../models/user.models';
import { getAuthErrorMessage } from '../../../../core/auth/auth-error';
import { validManagementText } from '../../../../core/auth/management-text';

type DetailTab = 'profile' | 'security' | 'history';
type Action = 'profile' | 'email' | 'status' | 'promote' | 'unlock' | 'resend';

const STATUS: Record<UserStatus, string> = {
  ACTIVE: 'ใช้งานอยู่', PENDING_ACTIVATION: 'รอเปิดใช้งาน',
  SUSPENDED: 'ระงับชั่วคราว', INACTIVE: 'ปิดใช้งาน',
};
const ACTION: Record<Action, string> = {
  profile: 'แก้ไขชื่อและนามสกุล', email: 'เปลี่ยนอีเมล',
  status: 'เปลี่ยนสถานะบัญชี', promote: 'เลื่อนสิทธิ์เป็น Admin',
  unlock: 'ปลดล็อกบัญชี', resend: 'ส่งคำเชิญใหม่',
};

// Filter through the actual server-side eventType parameter; do not show per-login rows.
export const MANAGEMENT_EVENTS = [{"value": "EMPLOYEE_PROFILE_UPDATED", "label": "แก้ไขข้อมูลพนักงาน"}, {"value": "SELF_PROFILE_UPDATED", "label": "แก้ไขโปรไฟล์ของตนเอง"}, {"value": "EMPLOYEE_EMAIL_CHANGED", "label": "เปลี่ยนอีเมล"}, {"value": "EMPLOYEE_SUSPENDED", "label": "ระงับบัญชี"}, {"value": "EMPLOYEE_RESTORED", "label": "ยกเลิกการระงับ"}, {"value": "EMPLOYEE_DEACTIVATED", "label": "ปิดบัญชี"}, {"value": "EMPLOYEE_REACTIVATED", "label": "เปิดบัญชีอีกครั้ง"}, {"value": "PENDING_ACCOUNT_CANCELLED", "label": "ยกเลิกบัญชีรอเปิดใช้งาน"}, {"value": "PENDING_ACCOUNT_RESTORED", "label": "คืนสถานะรอเปิดใช้งาน"}, {"value": "ADMIN_INVITATION", "label": "เชิญบัญชี Admin"}, {"value": "INITIAL_INVITATION", "label": "ส่งคำเชิญครั้งแรก"}, {"value": "RESEND_INVITATION", "label": "ส่งคำเชิญใหม่"}, {"value": "ACTIVATION", "label": "เปิดใช้งานบัญชี"}, {"value": "LOGIN_LOCKED", "label": "ล็อกบัญชี"}, {"value": "ADMIN_UNLOCK", "label": "ปลดล็อกบัญชี (เหตุผล)"}, {"value": "PASSWORD_RESET", "label": "รีเซ็ตรหัสผ่าน"}, {"value": "PASSWORD_CHANGE", "label": "เปลี่ยนรหัสผ่าน"}, {"value": "EMPLOYEE_PROMOTED", "label": "เลื่อนสิทธิ์ผู้ใช้งาน"}] as readonly { value: string; label: string }[];

export function allowedStatuses(user: UserDetail): UserStatus[] {
  if (user.profile.role !== 'EMPLOYEE') return [];
  switch (user.profile.status) {
    case 'ACTIVE': return ['SUSPENDED', 'INACTIVE'];
    case 'SUSPENDED': return ['ACTIVE', 'INACTIVE'];
    case 'PENDING_ACTIVATION': return ['INACTIVE'];
    case 'INACTIVE': return [user.activatedAt ? 'ACTIVE' : 'PENDING_ACTIVATION'];
  }
}

@Component({
  selector: 'app-user-detail',
  imports: [RouterLink, FormsModule],
  templateUrl: './user-detail.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class UserDetailPage {
  private readonly api = inject(UserApiService);
  private readonly route = inject(ActivatedRoute);
  private readonly destroy = inject(DestroyRef);
  @ViewChild('confirmation') private confirmation!: ElementRef<HTMLDialogElement>;

  private id: number | null = null;
  private version = 0;
  private read?: Subscription;
  private historyRead?: Subscription;

  readonly detail = signal<UserDetail | null>(null);
  readonly loading = signal(false);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly success = signal('');
  readonly tab = signal<DetailTab>('profile');
  readonly tabs: { key: DetailTab; label: string }[] = [
    {key:'profile',label:'ข้อมูลบัญชี'}, {key:'security',label:'ความปลอดภัย'},
    {key:'history',label:'ประวัติกิจกรรม'},
  ];
  readonly statusLabel = STATUS;
  readonly actionLabel = ACTION;
  readonly statusOptions = computed(() => {
    const user = this.detail();
    return user ? allowedStatuses(user) : [];
  });

  readonly history = signal<SecurityHistoryPage | null>(null);
  readonly historyLoading = signal(false);
  readonly historyError = signal('');
  readonly events = MANAGEMENT_EVENTS;
  readonly historyType = signal(this.events[0].value);
  readonly historySize = signal(10);

  readonly action = signal<Action | null>(null);
  readonly firstName = signal('');
  readonly lastName = signal('');
  readonly email = signal('');
  readonly reason = signal('');
  readonly nextStatus = signal<UserStatus | null>(null);
  readonly confirmed = signal(false);
  readonly dialogError = signal('');
  // If a write has an uncertain result, do not allow blind resubmission.
  readonly needsReload = signal(false);

  constructor() {
    this.route.paramMap.pipe(takeUntilDestroyed(this.destroy)).subscribe(params => {
      this.version++;
      this.read?.unsubscribe();
      this.historyRead?.unsubscribe();
      this.closeDialog(true);
      this.detail.set(null);
      this.history.set(null);
      this.historyLoading.set(false);
      this.error.set('');
      this.success.set('');
      this.needsReload.set(false);
      this.tab.set('profile');
      this.historyType.set(this.events[0].value);
      const raw = params.get('id') ?? '';
      const id = Number(raw);
      this.id = /^[1-9]\d*$/.test(raw) && Number.isSafeInteger(id) ? id : null;
      if (this.id === null) {
        this.loading.set(false);
        this.error.set('รหัสผู้ใช้งานไม่ถูกต้อง');
        return;
      }
      this.reload();
    });
  }

  reload(): void {
    if (this.id === null) return;
    const version = this.version;
    this.read?.unsubscribe();
    this.historyRead?.unsubscribe();
    this.detail.set(null);
    this.history.set(null);
    this.historyLoading.set(false);
    this.error.set('');
    this.loading.set(true);
    this.read = this.api.getUser(this.id).pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => { if (version === this.version) this.loading.set(false); }),
    ).subscribe({
      next: user => {
        if (version !== this.version) return;
        if (user.profile.id !== this.id) {
          this.error.set('ข้อมูลบัญชีไม่ตรงกับรหัสที่ร้องขอ');
          return;
        }
        this.detail.set(user);
        this.needsReload.set(false);
        if (this.tab() === 'history') this.loadHistory(0);
      },
      error: error => {
        if (version === this.version) this.error.set(this.message(error));
      },
    });
  }

  selectTab(tab: DetailTab): void {
    if (this.busy() || this.action()) return;
    this.tab.set(tab);
    if (tab === 'history' && this.detail()) this.loadHistory(0);
    else {
      this.historyRead?.unsubscribe();
      this.historyLoading.set(false);
    }
  }

  onTabKey(event: KeyboardEvent, index: number): void {
    const next = event.key === 'ArrowRight' ? (index + 1) % 3
      : event.key === 'ArrowLeft' ? (index + 2) % 3
      : event.key === 'Home' ? 0 : event.key === 'End' ? 2 : -1;
    if (next < 0 || this.busy()) return;
    event.preventDefault();
    this.selectTab(this.tabs[next].key);
    const tabList = (event.currentTarget as HTMLElement).parentElement;
    tabList?.querySelectorAll<HTMLButtonElement>('[role=tab]')[next]?.focus();
  }

  setHistoryType(value: string): void {
    if (!this.events.some(event => event.value === value)) return;
    this.historyType.set(value);
    this.loadHistory(0);
  }

  setHistorySize(value: number): void {
    if (![10, 25, 50, 100].includes(value)) return;
    this.historySize.set(value);
    this.loadHistory(0);
  }

  loadHistory(page: number): void {
    if (!this.detail() || this.id === null || !Number.isSafeInteger(page) || page < 0 || this.busy()) return;
    const version = this.version;
    this.historyRead?.unsubscribe();
    this.history.set(null);
    this.historyError.set('');
    this.historyLoading.set(true);
    const eventType = this.historyType();
    this.historyRead = this.api.getSecurityHistory(this.id, page, this.historySize(), eventType).pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => { if (version === this.version) this.historyLoading.set(false); }),
    ).subscribe({
      next: result => {
        if (version !== this.version || eventType !== this.historyType()) return;
        // Defense in depth; server filtering is still required for accurate pagination.
        if (result.content.some(item => item.eventType !== eventType)) {
          this.historyError.set('ผลประวัติไม่ตรงกับตัวกรอง กรุณาแจ้งผู้ดูแลระบบ');
          return;
        }
        this.history.set(result);
      },
      error: error => {
        if (version === this.version) this.historyError.set(this.message(error));
      },
    });
  }

  can(action: Action): boolean {
    const user = this.detail();
    if (!user || this.loading() || this.needsReload() || this.busy()) return false;
    switch (action) {
      case 'profile': case 'email': return user.profile.role === 'EMPLOYEE';
      case 'status': return this.statusOptions().length > 0;
      case 'promote': return user.profile.role === 'EMPLOYEE' && user.profile.status === 'ACTIVE' && user.locked === false;
      case 'unlock': return user.locked === true;
      case 'resend': return user.profile.status === 'PENDING_ACTIVATION';
    }
  }

  openDialog(action: Action): void {
    const user = this.detail();
    if (!user || !this.can(action) || this.action()) return;
    this.success.set('');
    this.dialogError.set('');
    this.firstName.set(user.profile.firstName);
    this.lastName.set(user.profile.lastName);
    this.email.set(user.profile.email);
    this.reason.set('');
    this.nextStatus.set(this.statusOptions()[0] ?? null);
    this.confirmed.set(false);
    this.action.set(action);
    this.confirmation.nativeElement.showModal();
  }

  closeDialog(force = false): void {
    if (this.busy() && !force) return;
    this.confirmation?.nativeElement.close();
    this.action.set(null);
    this.reason.set('');
    this.email.set('');
    this.firstName.set('');
    this.lastName.set('');
    this.confirmed.set(false);
    this.dialogError.set('');
  }

  onCancel(event: Event): void {
    event.preventDefault();
    this.closeDialog();
  }

  submit(): void {
    const user = this.detail();
    const action = this.action();
    if (!user || !action || !this.can(action) || this.id !== user.profile.id) return;
    this.dialogError.set('');
    const id = user.profile.id;
    const version = this.version;
    const reason = this.reason().trim();
    if (action !== 'profile' && !this.confirmed()) {
      this.dialogError.set('กรุณายืนยันก่อนดำเนินการ');
      return;
    }
    if (action !== 'profile' && action !== 'resend' && !validManagementText(this.reason(), 5, 500)) {
      this.dialogError.set('กรุณาระบุเหตุผล 5–500 ตัวอักษร โดยไม่มีอักขระควบคุม');
      return;
    }

    let request: Observable<unknown>;
    switch (action) {
      case 'profile': {
        if (!validManagementText(this.firstName(), 1, 100) || !validManagementText(this.lastName(), 1, 100)) {
          this.dialogError.set('กรุณากรอกชื่อและนามสกุล 1–100 ตัวอักษร');
          return;
        }
        request = this.api.updateProfile(id, {firstName:this.firstName().trim(), lastName:this.lastName().trim()});
        break;
      }
      case 'email': {
        const email = this.email().trim();
        if (email.length > 254 || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)
          || email.toLowerCase() === user.profile.email.toLowerCase()) {
          this.dialogError.set('กรุณากรอกอีเมลใหม่ที่ถูกต้องและไม่ซ้ำอีเมลเดิม');
          return;
        }
        request = this.api.changeEmail(id, {email, reason, confirmed:true});
        break;
      }
      case 'status': {
        const status = this.nextStatus();
        if (!status || !this.statusOptions().includes(status)) return;
        request = this.api.changeStatus(id, {status, reason, confirmed:true});
        break;
      }
      case 'promote': request = this.api.promote(id, {reason, confirmed:true}); break;
      case 'unlock': request = this.api.unlock(id, reason); break;
      case 'resend': request = this.api.resendInvitation(id); break;
    }

    this.busy.set(true);
    request.pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => this.busy.set(false)),
    ).subscribe({
      next: () => {
        this.busy.set(false);
        if (version !== this.version) return;
        this.closeDialog(true);
        this.success.set(action === 'resend'
          ? 'ระบบรับคำขอส่งคำเชิญใหม่แล้ว (ยังไม่ยืนยันการรับอีเมล)'
          : 'ดำเนินการสำเร็จ');
        this.reload();
      },
      error: error => {
        if (version !== this.version) return;
        const uncertain = error instanceof HttpErrorResponse && (error.status === 0 || error.status >= 500 || error.status === 409);
        if (uncertain) {
          this.needsReload.set(true);
          this.closeDialog(true);
          this.error.set(this.message(error) + ' กรุณาโหลดข้อมูลและตรวจสอบผลก่อนดำเนินการซ้ำ');
        } else if (error instanceof HttpErrorResponse && [401,403,404].includes(error.status)) {
          this.closeDialog(true);
          this.detail.set(null);
          this.history.set(null);
          this.error.set(this.message(error));
        } else {
          this.dialogError.set(this.message(error));
        }
      },
    });
  }

  date(value: string | null | undefined): string {
    if (!value || !Number.isFinite(Date.parse(value))) return '—';
    return new Intl.DateTimeFormat('th-TH', {calendar:'gregory', dateStyle:'medium', timeStyle:'short', timeZone:'Asia/Bangkok'}).format(new Date(value));
  }

  private message(error: unknown): string {
    if (error instanceof HttpErrorResponse && error.status === 404) return 'ไม่พบผู้ใช้งาน';
    return getAuthErrorMessage(error);
  }
}
