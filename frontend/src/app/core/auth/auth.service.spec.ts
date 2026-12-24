import { vi } from 'vitest';
import { AuthGenerationService } from './auth-generation.service';
import { AuthOperationLockService } from './auth-operation-lock.service';
import { AuthTabSyncService } from './auth-tab-sync.service';

import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';

import { AuthService } from './auth.service';
import { AuthStateService } from './auth-state.service';
import { CsrfTokenService } from './csrf-token.service';
import { AuthResponse } from './models/auth.models';

describe('AuthService', () => {
  let service: AuthService;
  let state: AuthStateService;
  let csrf: CsrfTokenService;
  let http: HttpTestingController;

  function createSession(): AuthResponse {
    const now = Date.now();

    return {
      accessToken: 'mock-access-token',
      expiresAt: new Date(
        now + 15 * 60000,
      ).toISOString(),
      sessionExpiresAt: new Date(
        now + 8 * 60 * 60000,
      ).toISOString(),
      userId: 1,
      role: 'ADMIN',
    };
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });

    service = TestBed.inject(AuthService);
    state = TestBed.inject(AuthStateService);
    csrf = TestBed.inject(CsrfTokenService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
  });

  it('should expose an empty authentication state initially', () => {
    expect(service.hasSession()).toBe(false);
    expect(service.userId()).toBeNull();
    expect(service.role()).toBeNull();
    expect(service.isAdmin()).toBe(false);
  });

  it('should expose the current authentication state', () => {
    const response = createSession();

    state.setSession(response);

    expect(service.hasSession()).toBe(true);
    expect(service.userId()).toBe(1);
    expect(service.role()).toBe('ADMIN');
    expect(service.isAdmin()).toBe(true);
    expect(service.expiresAt()).toBe(response.expiresAt);
    expect(service.sessionExpiresAt())
      .toBe(response.sessionExpiresAt);
  });

  it('should clear local authentication state', () => {
    state.setSession(createSession());

    service.clearLocalAuthentication();

    expect(service.hasSession()).toBe(false);
    expect(service.userId()).toBeNull();
    expect(service.role()).toBeNull();
    expect(state.getValidAccessToken()).toBeNull();
  });

  it('should clear the cached CSRF token', () => {
    csrf.getToken().subscribe();

    http.expectOne('/api/auth/csrf').flush({
      token: 'old-token',
    });

    service.clearLocalAuthentication();

    let result: string | undefined;

    csrf.getToken().subscribe(value => {
      result = value;
    });

    http.expectOne('/api/auth/csrf').flush({
      token: 'new-token',
    });

    expect(result).toBe('new-token');
  });

  it('should not send a logout request when clearing local state', () => {
    state.setSession(createSession());

    service.clearLocalAuthentication();

    http.expectNone('/api/auth/logout');
  });

  it('clears an idle session at its absolute deadline', async () => {
    vi.useFakeTimers();
    try {
      TestBed.inject(AuthGenerationService).begin();
      state.setSession(createSession());
      TestBed.tick();
      await vi.advanceTimersByTimeAsync(8 * 60 * 60000 - 1);
      expect(service.hasSession()).toBe(true);
      await vi.advanceTimersByTimeAsync(1);
      expect(service.hasSession()).toBe(false);
      expect(state.getValidAccessToken()).toBeNull();
    } finally {
      vi.useRealTimers();
      localStorage.removeItem('bookedmr.auth.generation');
    }
  });

  describe('Password Session Invalidation', () => {
    let generation: AuthGenerationService;
    let lock: AuthOperationLockService;
    let tabSync: AuthTabSyncService;

    beforeEach(() => {
      generation = TestBed.inject(AuthGenerationService);
      lock = TestBed.inject(AuthOperationLockService);
      tabSync = TestBed.inject(AuthTabSyncService);

      vi.spyOn(lock, 'run').mockImplementation(
        async operation => operation(),
      );

      vi.spyOn(tabSync, 'publish')
        .mockImplementation(() => {});
    });

    afterEach(() => {
      localStorage.removeItem('bookedmr.auth.generation');
      vi.restoreAllMocks();
    });

    it('captures the current session generation', () => {
      const marker = generation.begin();

      expect(service.captureSessionGeneration())
        .toBe(marker);
    });

    it('clears authentication after password change', async () => {
      const marker = generation.begin();
      state.setSession(createSession());

      await service.invalidatePasswordSession(marker);

      expect(service.hasSession()).toBe(false);
      expect(state.getValidAccessToken()).toBeNull();
      expect(generation.isCurrent(marker)).toBe(false);
    });

    it('publishes session invalidation to other tabs', async () => {
      const marker = generation.begin();
      state.setSession(createSession());

      await service.invalidatePasswordSession(marker);

      expect(tabSync.publish)
        .toHaveBeenCalledWith('SESSION_INVALIDATED');
    });

    it('preserves a newer session generation', async () => {
      const oldMarker = generation.begin();
      const newMarker = generation.begin();

      state.setSession(createSession());

      await service.invalidatePasswordSession(oldMarker);

      expect(service.hasSession()).toBe(true);
      expect(generation.isCurrent(newMarker)).toBe(true);
      expect(tabSync.publish).not.toHaveBeenCalled();
    });

    it('uses the authentication operation lock', async () => {
      const marker = generation.begin();

      await service.invalidatePasswordSession(marker);

      expect(lock.run).toHaveBeenCalledTimes(1);
    });

    it('clears local state if broadcast fails', async () => {
      const marker = generation.begin();
      state.setSession(createSession());

      vi.mocked(tabSync.publish).mockImplementation(() => {
        throw new Error('Broadcast unavailable');
      });

      await expect(
        service.invalidatePasswordSession(marker),
      ).rejects.toThrow();

      expect(service.hasSession()).toBe(false);
      expect(state.getValidAccessToken()).toBeNull();
    });

    it('does not send an additional logout request', async () => {
      const marker = generation.begin();
      state.setSession(createSession());

      await service.invalidatePasswordSession(marker);

      http.expectNone('/api/auth/logout');
    });
  });
});
