import { inject, Injectable } from '@angular/core';

import {
  catchError,
  throwError,
  defer,
  finalize,
  firstValueFrom,
  from,
  Observable,
  shareReplay,
} from 'rxjs';

import { AuthApiService } from './auth-api.service';
import { AuthStateService } from './auth-state.service';
import { CsrfTokenService } from './csrf-token.service';
import { AuthOperationLockService } from './auth-operation-lock.service';

import { AuthGenerationService } from './auth-generation.service';
import { AuthTabSyncService } from './auth-tab-sync.service';

@Injectable({
  providedIn: 'root',
})
export class RefreshCoordinatorService {
  private readonly api = inject(AuthApiService);
  private readonly state = inject(AuthStateService);
  private readonly csrf = inject(CsrfTokenService);
  private readonly lock = inject(AuthOperationLockService);
  private readonly authGeneration = inject(AuthGenerationService);

  private readonly tabSync = inject(AuthTabSyncService);

  private pendingRefresh: { marker: string | null; request: Observable<string> } | null = null;
  private generation = 0;

  refresh(): Observable<string> {
    return this.rotate(false);
  }

  async restore(): Promise<void> {
    if (this.state.hasSession() || !this.tabSync.isSupported() || !this.authGeneration.resume()) {
      return;
    }
    await firstValueFrom(this.rotate(true));
  }

  private rotate(restoring: boolean): Observable<string> {
    return defer(() => {
      const expectedMarker = this.authGeneration.capture();
      if (this.pendingRefresh?.marker === expectedMarker) {
        return this.pendingRefresh.request;
      }

      const generation = this.generation;
      const ownsSession = () =>
        generation === this.generation && this.authGeneration.capture() === expectedMarker;
      const expectedSid = this.state.getSessionId();

      const expectedUserId = this.state.userId();
      const expectedSessionExpiry = this.state.sessionExpiresAt();

      const request = defer(() =>
        from(
          this.lock.run(async () => {
            try {
              this.assertCurrent(generation, expectedMarker, restoring);

              if (!restoring && !expectedSid) {
                throw new Error('Invalid authentication session');
              }

              this.csrf.clearToken();

              await firstValueFrom(this.csrf.getToken(true));

              this.assertCurrent(generation, expectedMarker, restoring);

              const response = await firstValueFrom(this.api.refresh(true));

              this.assertCurrent(generation, expectedMarker, restoring);

              const sid = this.state.getSessionId(response.accessToken);
              if (
                !sid ||
                (!restoring &&
                  (expectedUserId === null ||
                    response.userId !== expectedUserId ||
                    sid !== expectedSid ||
                    Date.parse(response.sessionExpiresAt) !==
                      Date.parse(expectedSessionExpiry ?? '')))
              ) {
                throw new Error('Authentication session changed');
              }

              this.state.setSession(response);

              const token = this.state.getValidAccessToken();

              if (!token) {
                throw new Error('Invalid refreshed access token');
              }

              return token;
            } catch (error) {
              if (ownsSession()) {
                this.endSession(expectedMarker);
              }

              throw error;
            }
          }),
        ),
      ).pipe(
        catchError((error) => {
          if (ownsSession()) {
            this.authGeneration.clearLocal();
            this.invalidate();
          }

          return throwError(() => error);
        }),
        finalize(() => {
          if (this.pendingRefresh?.request === request) {
            this.pendingRefresh = null;
          }
        }),
        shareReplay({
          bufferSize: 1,
          refCount: false,
        }),
      );

      this.pendingRefresh = { marker: expectedMarker, request };

      return request;
    });
  }

  // Called by the current lock owner. Never remove another account's marker.
  endSession(marker: string | null): void {
    if (!marker || this.authGeneration.capture() !== marker) return;

    try {
      if (this.authGeneration.isCurrent(marker)) {
        this.authGeneration.invalidate();
        this.tabSync.publish('SESSION_INVALIDATED');
      }
    } finally {
      this.authGeneration.clearLocal();
      this.invalidate();
    }
  }

  invalidate(): void {
    this.generation++;
    this.pendingRefresh = null;
    this.state.clearSession();
    this.csrf.clearToken();
  }

  private assertCurrent(generation: number, marker: string | null, restoring: boolean): void {
    if (
      generation !== this.generation ||
      !this.authGeneration.isCurrent(marker) ||
      (restoring ? this.state.hasSession() : this.state.isSessionExpired())
    ) {
      throw new Error('Authentication operation invalidated');
    }
  }
}
