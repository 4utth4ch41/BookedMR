import {
  ChangeDetectionStrategy,
  DestroyRef,
  Component,
  inject,
  signal,
} from '@angular/core';

import {
  AbstractControl,
  FormBuilder,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';

import {
  LucideUserPlus,
  LucideInfo,
  LucideShieldCheck,
  LucideShieldAlert,
} from '@lucide/angular';

import { HttpErrorResponse } from '@angular/common/http';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';

import { AuthApiService } from '../../../../core/auth/auth-api.service';
import { getAuthErrorMessage } from '../../../../core/auth/auth-error';

import { validManagementText } from '../../../../core/auth/management-text';
import { usernameValidators } from '../../../../core/auth/username.validators';
import {
  InvitationRequest,
  UserRole,
} from '../../../../core/auth/models/auth.models';

function nameValidator(
  control: AbstractControl,
): ValidationErrors | null {
  const value = String(control.value ?? '').trim();
  const length = Array.from(value).length;

  if (length === 0) {
    return { required: true };
  }

  if (length > 100) {
    return { maxlength: true };
  }

  return null;
}

function roleValidator(
  control: AbstractControl,
): ValidationErrors | null {
  return control.value === 'EMPLOYEE' ||
    control.value === 'ADMIN'
    ? null
    : { invalidRole: true };
}

@Component({
  selector: 'app-admin-invitations',
  imports: [
    ReactiveFormsModule,
    LucideUserPlus,
    LucideInfo,
    LucideShieldCheck,
    LucideShieldAlert,
  ],
  templateUrl: './admin-invitations.html',
  styleUrl: './admin-invitations.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AdminInvitations {
  private readonly fb = inject(FormBuilder);

  private readonly api = inject(AuthApiService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly isLoading = signal(false);
  protected readonly isResending = signal(false);

  protected readonly errorMessage = signal('');
  protected readonly successMessage = signal('');

  protected readonly createdUser = signal<{
    userId: number;
    data: InvitationRequest;
  } | null>(null);

  protected readonly invitationForm =
    this.fb.nonNullable.group({
      firstName: ['', [nameValidator]],
      lastName: ['', [nameValidator]],
      username: ['', usernameValidators],
      email: [
        '',
        [
          Validators.required,
          Validators.email,
          Validators.maxLength(254),
        ],
      ],
      reason: [''],
      role: this.fb.nonNullable.control<UserRole>(
        'EMPLOYEE',
        [roleValidator],
      ),
    }, {
      validators: (control: AbstractControl): ValidationErrors | null =>
        control.get('role')?.value === 'ADMIN' &&
        !validManagementText(String(control.get('reason')?.value ?? ''), 5, 500)
          ? { adminReason: true } : null,
    });

  protected resetForm(): void {
    if (this.isLoading() || this.isResending()) {
      return;
    }

    this.invitationForm.reset({
      firstName: '',
      lastName: '',
      username: '',
      email: '',
      role: 'EMPLOYEE',
      reason: '',
    });

    this.invitationForm.enable({ emitEvent: false });
    this.createdUser.set(null);
    this.errorMessage.set('');
    this.successMessage.set('');
  }

  protected onSubmit(): void {
    if (this.isLoading() || this.isResending() || this.createdUser()) {
      return;
    }

    this.errorMessage.set('');
    this.successMessage.set('');
    this.invitationForm.markAllAsTouched();

    if (this.invitationForm.invalid) {
      return;
    }

    const value = this.invitationForm.getRawValue();

    const request: InvitationRequest = {
      firstName: value.firstName.trim(),
      lastName: value.lastName.trim(),
      username: value.username.toLowerCase(),
      email: value.email,
      role: value.role,
      ...(value.role === 'ADMIN' ? { reason: value.reason.trim() } : {}),
    };

    this.isLoading.set(true);
    this.invitationForm.disable({ emitEvent: false });

    this.api.inviteUser(request)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => {
          if (!this.createdUser()) {
            this.invitationForm.enable({ emitEvent: false });
          }

          this.isLoading.set(false);
        }),
      )
      .subscribe({
        next: (response) => {
          this.createdUser.set({
            userId: response.userId,
            data: request,
          });

          this.invitationForm.reset(undefined, {
            emitEvent: false,
          });

          this.successMessage.set(
            'สร้างบัญชีสำเร็จ — รอเปิดใช้งาน'
          );
        },
        error: (error: unknown) => {
          this.errorMessage.set(
            this.invitationError(error)
          );
        },
      });
  }

  protected resendInvitation(): void {
    const user = this.createdUser();

    if (!user || this.isLoading() || this.isResending()) {
      return;
    }

    this.errorMessage.set('');
    this.successMessage.set('');
    this.isResending.set(true);

    this.api.resendInvitation(user.userId)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.isResending.set(false)),
      )
      .subscribe({
        next: () => {
          this.successMessage.set(
            'ดำเนินการส่งคำเชิญใหม่สำเร็จ'
          );
        },
        error: (error: unknown) => {
          this.errorMessage.set(
            this.invitationError(error)
          );
        },
      });
  }

  private invitationError(error: unknown): string {
    const message = getAuthErrorMessage(error);

    if (
      error instanceof HttpErrorResponse &&
      (error.status === 0 || error.status >= 500)
    ) {
      return message +
        ' กรุณาตรวจสอบสถานะบัญชีหรือการส่งคำเชิญก่อนดำเนินการซ้ำ';
    }

    return message;
  }
}
