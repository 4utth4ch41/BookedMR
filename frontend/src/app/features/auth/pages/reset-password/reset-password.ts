import {
  ChangeDetectionStrategy,
  DestroyRef,
  Component,
  inject,
  signal,
} from '@angular/core';

import { Location } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';

import { AuthService } from '../../../../core/auth/auth.service';
import { getAuthErrorMessage } from '../../../../core/auth/auth-error';

import {
  AbstractControl,
  NonNullableFormBuilder,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';

import { ActivatedRoute, RouterLink } from '@angular/router';

// ตรวจสอบความยาวรหัสผ่านตาม Unicode Code Points
function passwordLengthValidator(
  control: AbstractControl,
): ValidationErrors | null {
  const length = Array.from(control.value as string).length;

  return length >= 15 && length <= 128
    ? null
    : { passwordLength: true };
}

// ตรวจสอบว่ารหัสผ่านทั้งสองช่องตรงกัน
function passwordsMatchValidator(
  control: AbstractControl,
): ValidationErrors | null {
  const password = control.get('password')?.value;
  const confirmation = control.get('confirmPassword')?.value;

  return password === confirmation
    ? null
    : { passwordMismatch: true };
}

@Component({
  selector: 'app-reset-password',
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './reset-password.html',
  styleUrl: './reset-password.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ResetPassword {
  private readonly fb = inject(NonNullableFormBuilder);
  private readonly route = inject(ActivatedRoute);
  private readonly location = inject(Location);
  private readonly auth = inject(AuthService);
  private readonly destroyRef = inject(DestroyRef);

  // เก็บ Token ในหน่วยความจำของ Component เท่านั้น
  private resetToken: string | null = null;
  private tokenVersion = 0;

  readonly hasToken = signal(false);
  readonly showPassword = signal(false);
  readonly showConfirmPassword = signal(false);
  readonly isLoading = signal(false);
  readonly isSuccess = signal(false);
  readonly errorMessage = signal('');

  readonly form = this.fb.group(
    {
      password: [
        '',
        [Validators.required, passwordLengthValidator],
      ],
      confirmPassword: ['', Validators.required],
    },
    {
      validators: passwordsMatchValidator,
    },
  );

  constructor() {
    this.route.queryParamMap
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(params => {
        const tokens = params.getAll('token');

        this.tokenVersion++;
        this.resetToken = null;
        this.hasToken.set(false);
        this.isSuccess.set(false);
        this.errorMessage.set('');

        this.form.reset(undefined, { emitEvent: false });
        this.showPassword.set(false);
        this.showConfirmPassword.set(false);

        if (
          tokens.length === 1 &&
          /^[A-Za-z0-9_-]{43}$/.test(tokens[0])
        ) {
          this.resetToken = tokens[0];
          this.hasToken.set(true);
        }

        if (params.has('token')) {
          this.location.replaceState('/reset-password');
        }
      });

    this.form.valueChanges
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => {
        if (!this.isLoading()) {
          this.errorMessage.set('');
        }
      });
  }

  togglePassword(): void {
    this.showPassword.update(value => !value);
  }

  toggleConfirmPassword(): void {
    this.showConfirmPassword.update(value => !value);
  }

  onSubmit(): void {
    // ป้องกันการส่ง Request ซ้ำ
    if (this.isLoading() || this.isSuccess()) {
      return;
    }

    this.errorMessage.set('');
    this.form.markAllAsTouched();

    if (!this.resetToken || this.form.invalid) {
      return;
    }

    // ส่งเฉพาะข้อมูลที่ Backend ต้องการ
    const submittedVersion = this.tokenVersion;

    const request = {
      token: this.resetToken,
      password: this.form.getRawValue().password,
    };

    this.isLoading.set(true);
    this.form.disable({ emitEvent: false });

    // ซ่อนรหัสผ่านระหว่างดำเนินการ
    this.showPassword.set(false);
    this.showConfirmPassword.set(false);

    this.auth.resetPassword(request)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => {
          this.form.reset(undefined, { emitEvent: false });
          this.form.enable({ emitEvent: false });
          this.isLoading.set(false);
        }),
      )
      .subscribe({
        next: () => {
          if (submittedVersion !== this.tokenVersion) {
            return;
          }

          // ตั้งรหัสผ่านใหม่สำเร็จ ไม่เก็บ Token ไว้อีก
          this.resetToken = null;
          this.hasToken.set(false);
          this.isSuccess.set(true);
        },
        error: (error: unknown) => {
          if (submittedVersion !== this.tokenVersion) {
            return;
          }

          if (
            error instanceof HttpErrorResponse &&
            error.error?.error === 'INVALID_TOKEN'
          ) {
            this.resetToken = null;
            this.hasToken.set(false);
            this.errorMessage.set(
              'ลิงก์ไม่ถูกต้องหรือหมดอายุแล้ว กรุณาขอลิงก์ตั้งรหัสผ่านใหม่'
            );
            return;
          }

          this.errorMessage.set(getAuthErrorMessage(error));
        },
      });
  }
}
