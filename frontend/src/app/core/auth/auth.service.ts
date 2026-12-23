import { inject, Injectable } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { defer, firstValueFrom, from } from 'rxjs';

import { AuthApiService } from './auth-api.service';
import { AuthStateService } from './auth-state.service';
import { CsrfTokenService } from './csrf-token.service';
import { AuthOperationLockService } from './auth-operation-lock.service';
import { RefreshCoordinatorService } from './refresh-coordinator.service';
import { AuthTabSyncService } from './auth-tab-sync.service';
import { AuthGenerationService } from './auth-generation.service';
import { LoginRequest } from './models/auth.models';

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

  constructor() {
    this.tabSync.events$.pipe(takeUntilDestroyed()).subscribe(() => {
      if (!this.generation.isCurrent()) {
        this.clearLocalAuthentication();
      }
    });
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
          const marker = this.generation.begin();

          try {
            this.tabSync.publish('ACCOUNT_CHANGED');

            await firstValueFrom(this.csrf.getToken(true));

            if (!this.generation.isCurrent(marker)) {
              throw new Error('Authentication operation invalidated');
            }

            const response = await firstValueFrom(this.api.login(request, true));

            if (!this.generation.isCurrent(marker)) {
              throw new Error('Authentication operation invalidated');
            }

            this.state.setSession(response);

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

  clearLocalAuthentication(): void {
    this.generation.clearLocal();
    this.refresh.invalidate();
  }
}
