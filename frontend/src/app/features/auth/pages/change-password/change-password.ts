import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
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

import { RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';

import { AuthService } from '../../../../core/auth/auth.service';
import { getAuthErrorMessage } from '../../../../core/auth/auth-error';

function passwordLengthValidator(
  control: AbstractControl,
): ValidationErrors | null {
  const length = Array.from(
    String(control.value ?? '')
  ).length;

  return length >= 15 && length <= 128
    ? null
    : { passwordLength: true };
}

function passwordsMatchValidator(
  control: AbstractControl,
): ValidationErrors | null {
  return control.get('password')?.value ===
    control.get('confirmPassword')?.value
    ? null
    : { passwordMismatch: true };
}

type PasswordField =
  | 'currentPassword'
  | 'password'
  | 'confirmPassword';

@Component({
  selector: 'app-change-password',
  imports: [
    ReactiveFormsModule,
    RouterLink,
  ],
  templateUrl: './change-password.html',
  styleUrl: './change-password.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ChangePassword {
  private readonly fb = inject(FormBuilder);
  private readonly auth = inject(AuthService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly marker = this.auth.captureSessionGeneration();

  readonly isLoading = signal(false);
  readonly isSuccess = signal(false);
  readonly errorMessage = signal('');
  readonly sessionWarning = signal(false);

  readonly fields: {
    key: PasswordField;
    label: string;
    autocomplete: string;
  }[] = [
    {
      key: 'currentPassword',
      label: 'รหัสผ่านปัจจุบัน',
      autocomplete: 'current-password',
    },
    {
      key: 'password',
      label: 'รหัสผ่านใหม่',
      autocomplete: 'new-password',
    },
    {
      key: 'confirmPassword',
      label: 'ยืนยันรหัสผ่านใหม่',
      autocomplete: 'new-password',
    },
  ];

  readonly visibility = signal<
    Record<PasswordField, boolean>
  >({
    currentPassword: false,
    password: false,
    confirmPassword: false,
  });

  readonly form = this.fb.nonNullable.group(
    {
      currentPassword: ['', Validators.required],
      password: [
        '',
        [
          Validators.required,
          passwordLengthValidator,
        ],
      ],
      confirmPassword: ['', Validators.required],
    },
    {
      validators: passwordsMatchValidator,
    },
  );

  togglePassword(field: PasswordField): void {
    this.visibility.update(value => ({
      ...value,
      [field]: !value[field],
    }));
  }

  onSubmit(): void {
    if (this.isLoading() || this.isSuccess()) {
      return;
    }

    this.errorMessage.set('');
    this.form.markAllAsTouched();

    if (this.form.invalid) {
      return;
    }

    const generation =
      this.auth.captureSessionGeneration();

    if (!generation || generation !== this.marker || !this.auth.hasSession()) {
      this.errorMessage.set(
        'กรุณาเข้าสู่ระบบใหม่ก่อนดำเนินการ'
      );
      return;
    }

    const value = this.form.getRawValue();

    const request = {
      currentPassword: value.currentPassword,
      password: value.password,
    };

    this.isLoading.set(true);
    this.form.disable({ emitEvent: false });

    this.auth.changePassword(request)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => {
          this.form.reset(undefined, {
            emitEvent: false,
          });

          this.visibility.set({
            currentPassword: false,
            password: false,
            confirmPassword: false,
          });

          if (!this.isSuccess()) {
            this.form.enable({ emitEvent: false });
          }

          this.isLoading.set(false);
        }),
      )
      .subscribe({
        next: ({ sessionWarning }) => {
          this.isSuccess.set(true);
          this.sessionWarning.set(sessionWarning);
        },
        error: (error: unknown) => {
          this.errorMessage.set(
            getAuthErrorMessage(error)
          );
        },
      });
  }
}
