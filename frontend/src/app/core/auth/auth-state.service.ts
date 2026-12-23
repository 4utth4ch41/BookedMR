import {
  computed,
  Injectable,
  signal,
} from '@angular/core';

import { AuthResponse } from './models/auth.models';

@Injectable({ providedIn: 'root' })
export class AuthStateService {
  private readonly session = signal<AuthResponse | null>(null);

  readonly userId = computed(
    () => this.session()?.userId ?? null,
  );

  readonly role = computed(
    () => this.session()?.role ?? null,
  );

  readonly expiresAt = computed(
    () => this.session()?.expiresAt ?? null,
  );

  readonly sessionExpiresAt = computed(
    () => this.session()?.sessionExpiresAt ?? null,
  );

  readonly hasSession = computed(
    () => this.session() !== null,
  );

  readonly isAdmin = computed(
    () => this.role() === 'ADMIN',
  );

  setSession(response: AuthResponse): void {
    const accessExpiry = Date.parse(response.expiresAt);
    const sessionExpiry = Date.parse(response.sessionExpiresAt);
    const now = Date.now();

    if (
      typeof response.accessToken !== 'string' ||
      !response.accessToken ||
      !Number.isSafeInteger(response.userId) ||
      response.userId <= 0 ||
      !['EMPLOYEE', 'ADMIN'].includes(response.role) ||
      !Number.isFinite(accessExpiry) ||
      !Number.isFinite(sessionExpiry) ||
      accessExpiry <= now ||
      sessionExpiry <= now ||
      accessExpiry > sessionExpiry
    ) {
      this.clearSession();
      throw new Error('Invalid authentication response');
    }

    this.session.set({ ...response });
  }

  getValidAccessToken(): string | null {
    const session = this.session();

    if (!session) {
      return null;
    }

    const now = Date.now();

    if (
      now >= Date.parse(session.expiresAt) ||
      now >= Date.parse(session.sessionExpiresAt)
    ) {
      return null;
    }

    return session.accessToken;
  }

  isSessionExpired(): boolean {
    const session = this.session();

    return !session ||
      Date.now() >= Date.parse(session.sessionExpiresAt);
  }

  needsRefresh(bufferMs = 60000): boolean {
    const session = this.session();

    if (!session || this.isSessionExpired()) {
      return false;
    }

    return Date.parse(session.expiresAt) - Date.now()
      <= bufferMs;
  }

  clearSession(): void {
    this.session.set(null);
  }
}
