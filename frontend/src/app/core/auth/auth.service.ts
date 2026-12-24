import { effect, inject, Injectable, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { defer, firstValueFrom, from, fromEvent, merge } from 'rxjs';

import { AuthApiService } from './auth-api.service';
import { AuthStateService } from './auth-state.service';
import { CsrfTokenService } from './csrf-token.service';
import { AuthOperationLockService } from './auth-operation-lock.service';
import { RefreshCoordinatorService } from './refresh-coordinator.service';
import { AuthTabSyncService } from './auth-tab-sync.service';
import { AuthGenerationService } from './auth-generation.service';
import { ChangePasswordRequest, LoginRequest, ResetPasswordRequest } from './models/auth.models';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly api = inject(AuthApiService);
  private readonly state = inject(AuthStateService);
  private readonly csrf = inject(CsrfTokenService);
  private readonly lock = inject(AuthOperationLockService);
  private readonly refresh = inject(RefreshCoordinatorService);
  private readonly tabSync = inject(AuthTabSyncService);
  private readonly generation = inject(AuthGenerationService);

  readonly userId = this.state.userId;
  readonly role = this.state.role;
  readonly hasSession = this.state.hasSession;
  readonly isAdmin = this.state.isAdmin;
  readonly expiresAt = this.state.expiresAt;
  readonly sessionExpiresAt = this.state.sessionExpiresAt;

  readonly notice = signal('');
  private restoration?: Promise<void>;
  private resetMarker: string | null = null;
  private pendingReset?: Promise<void>;

  constructor() {
    merge(
      this.tabSync.events$,
      fromEvent(window, 'storage'),
      fromEvent(window, 'pageshow'),
      fromEvent(window, 'focus'),
      fromEvent(document, 'visibilitychange'),
    )
      .pipe(takeUntilDestroyed())
      .subscribe(() => this.checkSession());

    effect((onCleanup) => {
      const expiry = this.sessionExpiresAt();
      if (!expiry) return;
      const timer = setTimeout(
        () => this.checkSession(),
        Math.max(0, Date.parse(expiry) - Date.now()),
      );
      onCleanup(() => clearTimeout(timer));
    });
  }

  private checkSession(): void {
    if (this.hasSession() && (!this.generation.isCurrent() || this.state.isSessionExpired())) {
      this.clearLocalAuthentication();
    }
  }

  restoreSession(): Promise<void> {
    // One bootstrap attempt only. A failed rotation must never be retried on navigation.
    return (this.restoration ??= this.refresh.restore().catch(() => {
      // The coordinator cleans up only the generation that attempted restoration.
      // Keep public recovery and login routes usable when storage or locks fail.
    }));
  }

  login(request: LoginRequest) {
    return defer(() => {
      const queuedMarker = this.generation.sharedMarker();
      const localMarker = this.generation.capture();

      return from(
        this.lock.run(async () => {
          if (!this.tabSync.isSupported()) {
            throw new Error('Authentication synchronization unavailable');
          }

          if (
            this.generation.sharedMarker() !== queuedMarker ||
            this.generation.capture() !== localMarker
          ) {
            throw new Error('Authentication operation invalidated');
          }

          this.clearLocalAuthentication();
          this.notice.set('');
          const marker = this.generation.prepareLogin();

          try {
            this.tabSync.publish('ACCOUNT_CHANGED');

            await firstValueFrom(this.csrf.getToken(true));

            if (!this.generation.isPendingLogin(marker)) {
              throw new Error('Authentication operation invalidated');
            }

            const response = await firstValueFrom(this.api.login(request, true));

            if (!this.generation.isPendingLogin(marker)) {
              throw new Error('Authentication operation invalidated');
            }

            this.state.setSession(response);
            this.generation.begin();

            return response;
          } catch (error) {
            if (this.generation.capture() === marker) {
              try {
                this.generation.invalidate();
              } finally {
                this.clearLocalAuthentication();
              }
            }

            throw error;
          }
        }),
      );
    });
  }

  captureSessionGeneration(): string | null {
    return this.generation.capture();
  }

  async invalidatePasswordSession(expectedGeneration: string | null): Promise<void> {
    await this.lock.run(async () => this.refresh.endSession(expectedGeneration));
  }

  resetPassword(request: ResetPasswordRequest) {
    return defer(() => {
      const marker = this.generation.capture();
      const post = this.api.resetPassword(request);
      if (!marker || !this.hasSession()) return post;

      // Keep the navigation check alive if the user leaves during the POST.
      // The reset token itself never identifies its owner to this browser.
      const result = firstValueFrom(post);
      this.pendingReset = result.then(
        () => {
          if (this.generation.isCurrent(marker)) this.resetMarker = marker;
        },
        () => {
          // The original rejection is delivered to the form, with no replay.
        },
      );
      return result;
    });
  }

  async confirmSessionAfterReset(): Promise<boolean> {
    if (this.pendingReset) await this.pendingReset;
    this.pendingReset = undefined;
    const marker = this.resetMarker;
    if (marker && this.generation.isCurrent(marker) && !this.state.isSessionExpired()) {
      try {
        // Let the server distinguish a revoked session from an unrelated account.
        await firstValueFrom(this.refresh.refresh());
      } catch {
        // A failed rotation already fails closed. Guards will see the resulting state.
      } finally {
        if (this.resetMarker === marker) this.resetMarker = null;
      }
    }
    return true;
  }

  changePassword(request: ChangePasswordRequest) {
    const marker = this.generation.capture();
    return defer(() => from(this.finishSession(marker, request)));
  }

  logout() {
    const marker = this.generation.capture();
    return defer(() => from(this.finishSession(marker)));
  }

  private async finishSession(
    marker: string | null,
    change?: ChangePasswordRequest,
  ): Promise<{ sessionWarning: boolean }> {
    const assertCurrent = () => {
      if (!this.generation.isCurrent(marker) || this.state.isSessionExpired()) {
        throw new Error('Authentication operation invalidated');
      }
    };

    assertCurrent();
    // Join a rotation before acquiring the mutation lock. Never await a queued
    // refresh while holding the same lock, or replay the POST on failure.
    if (this.state.needsRefresh()) {
      await firstValueFrom(this.refresh.refresh());
    }
    assertCurrent();

    return this.lock.run(async () => {
      assertCurrent();
      if (!this.state.getValidAccessToken()) {
        throw new Error('Access token expired while waiting for the lock');
      }
      this.csrf.clearToken();
      // The promise owns the HTTP subscription, even after the view is destroyed.
      await firstValueFrom(change ? this.api.changePassword(change, true) : this.api.logout(true));
      if (!this.generation.isCurrent(marker)) {
        throw new Error('Authentication operation invalidated');
      }

      let sessionWarning = false;
      try {
        this.refresh.endSession(marker);
      } catch {
        // The server already committed the operation. Do not invite a second submission.
        sessionWarning = true;
      }
      this.notice.set(change ? 'เปลี่ยนรหัสผ่านสำเร็จ กรุณาเข้าสู่ระบบด้วยรหัสผ่านใหม่' : 'ออกจากระบบแล้ว');
      if (sessionWarning) {
        this.notice.update((message) => message + ' กรุณาปิดแท็บอื่นเพื่อความปลอดภัย');
      }
      return { sessionWarning };
    });
  }

  clearLocalAuthentication(): void {
    this.resetMarker = null;
    this.generation.clearLocal();
    this.refresh.invalidate();
  }
}
