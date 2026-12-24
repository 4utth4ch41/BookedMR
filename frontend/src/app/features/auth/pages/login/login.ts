import {
  ChangeDetectionStrategy,
  Component,
  inject,
  signal,
} from '@angular/core';

import {
  FormBuilder,
  ReactiveFormsModule,
  Validators,
} from '@angular/forms';

import {
  ActivatedRoute,
  Router,
  RouterLink,
} from '@angular/router';

import {
  LucideUser,
  LucideLockKeyhole,
  LucideEye,
  LucideEyeOff,
  LucideArrowRight,
  LucideLoaderCircle,
  LucideCircleAlert,
} from '@lucide/angular';

import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DestroyRef } from '@angular/core';
import { concatMap, finalize } from 'rxjs';

import { usernameValidators } from '../../../../core/auth/username.validators';
import { AuthService } from '../../../../core/auth/auth.service';
import { getAuthErrorMessage } from '../../../../core/auth/auth-error';

@Component({
  selector: 'app-login',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    LucideUser,
    LucideLockKeyhole,
    LucideEye,
    LucideEyeOff,
    LucideArrowRight,
    LucideLoaderCircle,
    LucideCircleAlert,
  ],
  templateUrl: './login.html',
  styleUrl: './login.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Login {

  private readonly fb = inject(FormBuilder);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly notice = this.auth.notice;
  protected readonly showPassword = signal(false);
  protected readonly isLoading = signal(false);
  protected readonly errorMessage = signal('');

  protected readonly loginForm = this.fb.nonNullable.group({
    username: ['', usernameValidators],
    password: [
      '',
      Validators.required,
    ],
  });

  protected togglePassword(): void {
    this.showPassword.update(value => !value);
  }

  protected onSubmit(): void {
    if (this.isLoading()) {
      return;
    }

    this.errorMessage.set('');
    this.loginForm.markAllAsTouched();

    if (this.loginForm.invalid) {
      return;
    }

    const credentials = this.loginForm.getRawValue();

    this.isLoading.set(true);
    this.showPassword.set(false);
    this.loginForm.disable();

    this.auth.login(credentials).pipe(
      concatMap(() => {
        this.loginForm.controls.password.reset('');
        return this.navigateAfterLogin();
      }),
      takeUntilDestroyed(this.destroyRef),
      finalize(() => {
        this.loginForm.controls.password.reset('');
        this.loginForm.enable();
        this.isLoading.set(false);
      }),
    ).subscribe({
      error: (error: unknown) => {
        this.errorMessage.set(getAuthErrorMessage(error));
      },
    });
  }

  private async navigateAfterLogin(): Promise<void> {
    const target = this.getSafeReturnUrl();

    try {
      const navigated = await this.router.navigateByUrl(
        target,
        { replaceUrl: true },
      );

      if (!navigated && !this.destroyRef.destroyed) {
        const fallback = await this.router.navigateByUrl(
          '/home',
          { replaceUrl: true },
        );

        if (!fallback && !this.destroyRef.destroyed) {
          this.errorMessage.set(
            'ไม่สามารถเปิดหน้าถัดไปได้ กรุณาลองใหม่อีกครั้ง',
          );
        }
      }
    } catch {
      this.errorMessage.set(
        'ไม่สามารถเปิดหน้าถัดไปได้ กรุณาลองใหม่อีกครั้ง',
      );
    }
  }

  private getSafeReturnUrl(): string {
    const targets =
      this.route.snapshot.queryParamMap.getAll('returnUrl');

    if (targets.length !== 1) {
      return '/home';
    }

    const allowedPaths = new Set([
      '/home',
      '/schedule',
      '/my-bookings',
      '/profile',
      '/change-password',
      '/admin/invitations',
      '/admin/users',
    ]);

    const target = targets[0];

    if (!allowedPaths.has(target)) {
      return '/home';
    }

    if (
      target.startsWith('/admin/') &&
      !this.auth.isAdmin()
    ) {
      return '/home';
    }

    return target;
  }

}
