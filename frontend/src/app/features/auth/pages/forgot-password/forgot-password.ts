import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  inject,
  signal,
} from '@angular/core';

import {
  FormBuilder,
  ReactiveFormsModule,
  Validators,
} from '@angular/forms';

import { RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';

import {
  LucideMail,
  LucideInfo,
  LucideArrowLeft,
  LucideCircleCheck,
} from '@lucide/angular';

import { AuthApiService } from '../../../../core/auth/auth-api.service';
import { getAuthErrorMessage } from '../../../../core/auth/auth-error';

@Component({
  selector: 'app-forgot-password',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    LucideMail,
    LucideInfo,
    LucideArrowLeft,
    LucideCircleCheck,
  ],
  templateUrl: './forgot-password.html',
  styleUrl: './forgot-password.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ForgotPassword {
  private readonly fb = inject(FormBuilder);
  private readonly api = inject(AuthApiService);
  private readonly destroyRef = inject(DestroyRef);

  readonly isLoading = signal(false);
  readonly isSuccess = signal(false);
  readonly errorMessage = signal('');

  readonly form = this.fb.nonNullable.group({
    email: [
      '',
      [
        Validators.required,
        Validators.email,
        Validators.maxLength(254),
      ],
    ],
  });

  onSubmit(): void {
    // ป้องกันการส่งคำขอซ้ำ
    if (this.isLoading() || this.isSuccess()) {
      return;
    }

    this.errorMessage.set('');
    this.form.markAllAsTouched();

    if (this.form.invalid) {
      return;
    }

    const request = {
      email: this.form.getRawValue().email,
    };

    this.isLoading.set(true);
    this.form.disable({ emitEvent: false });

    this.api.forgotPassword(request)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => {
          if (!this.isSuccess()) {
            this.form.enable({ emitEvent: false });
          }

          this.isLoading.set(false);
        }),
      )
      .subscribe({
        next: () => {
          // ไม่เปิดเผยว่าอีเมลนี้มีบัญชีอยู่จริงหรือไม่
          this.isSuccess.set(true);
          this.form.reset(undefined, {
            emitEvent: false,
          });
        },
        error: (error: unknown) => {
          this.errorMessage.set(
            getAuthErrorMessage(error)
          );
        },
      });
  }
}
