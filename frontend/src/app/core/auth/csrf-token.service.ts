import { inject, Injectable, signal } from '@angular/core';

import {
  defer,
  finalize,
  map,
  Observable,
  of,
  shareReplay,
} from 'rxjs';

import { AuthApiService } from './auth-api.service';

@Injectable({ providedIn: 'root' })
export class CsrfTokenService {
  private readonly api = inject(AuthApiService);

  private readonly token = signal<string | null>(null);

  private pendingRequest: { request: Observable<string>; lockHeld: boolean } | null = null;
  private generation = 0;

  getToken(lockHeld = false): Observable<string> {
    return defer(() => {
      const existingToken = this.token();

      if (existingToken) {
        return of(existingToken);
      }

      if (this.pendingRequest) {
        // A lock owner cannot await a flight that needs the same exclusive lock.
        if (lockHeld && !this.pendingRequest.lockHeld) {
          throw new Error('CSRF request waiting for authentication lock');
        }
        return this.pendingRequest.request;
      }

      const generation = this.generation;

      const request = this.api.getCsrfToken(lockHeld).pipe(
        map(response => {
          if (
            typeof response.token !== 'string' ||
            !response.token.trim()
          ) {
            throw new Error('Invalid CSRF response');
          }

          if (generation !== this.generation) {
            throw new Error('CSRF request invalidated');
          }

          this.token.set(response.token);
          return response.token;
        }),
        finalize(() => {
          if (this.pendingRequest?.request === request) {
            this.pendingRequest = null;
          }
        }),
        shareReplay({
          bufferSize: 1,
          refCount: false,
        }),
      );

      this.pendingRequest = { request, lockHeld };

      return request;
    });
  }

  clearToken(): void {
    this.generation++;
    this.token.set(null);
    this.pendingRequest = null;
  }
}
