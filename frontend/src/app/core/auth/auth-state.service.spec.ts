import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';

import { AuthStateService } from './auth-state.service';
import { AuthResponse } from './models/auth.models';

describe('AuthStateService', () => {
  let state: AuthStateService;

  const start = Date.parse('2026-12-23T00:00:00Z');

  const response: AuthResponse = {
    accessToken: 'mock-access-token',
    expiresAt: new Date(start + 15 * 60000).toISOString(),
    sessionExpiresAt: new Date(
      start + 8 * 60 * 60000,
    ).toISOString(),
    userId: 1,
    role: 'EMPLOYEE',
  };

  beforeEach(() => {
    vi.useFakeTimers();
    vi.setSystemTime(start);

    TestBed.configureTestingModule({});

    state = TestBed.inject(AuthStateService);
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('should start without a session', () => {
    expect(state.hasSession()).toBe(false);
    expect(state.userId()).toBeNull();
    expect(state.role()).toBeNull();
    expect(state.isAdmin()).toBe(false);
    expect(state.getValidAccessToken()).toBeNull();
    expect(state.isSessionExpired()).toBe(true);
  });

  it('should store a valid authentication response', () => {
    state.setSession(response);

    expect(state.hasSession()).toBe(true);
    expect(state.userId()).toBe(1);
    expect(state.role()).toBe('EMPLOYEE');
    expect(state.expiresAt()).toBe(response.expiresAt);
    expect(state.sessionExpiresAt())
      .toBe(response.sessionExpiresAt);
    expect(state.getValidAccessToken())
      .toBe(response.accessToken);
  });

  it('should identify an admin role', () => {
    state.setSession({
      ...response,
      role: 'ADMIN',
    });

    expect(state.isAdmin()).toBe(true);
  });

  it('should copy the authentication response', () => {
    const input = { ...response };

    state.setSession(input);

    input.accessToken = 'modified-token';

    expect(state.getValidAccessToken())
      .toBe(response.accessToken);
  });

  it('should reject an expired access token', () => {
    state.setSession(response);

    vi.setSystemTime(start + 15 * 60000);

    expect(state.getValidAccessToken()).toBeNull();
    expect(state.isSessionExpired()).toBe(false);
  });

  it('should identify an expired session', () => {
    state.setSession(response);

    vi.setSystemTime(start + 8 * 60 * 60000);

    expect(state.isSessionExpired()).toBe(true);
    expect(state.getValidAccessToken()).toBeNull();
    expect(state.needsRefresh()).toBe(false);
  });

  it('should not refresh a newly issued token', () => {
    state.setSession(response);

    expect(state.needsRefresh()).toBe(false);
  });

  it('should request refresh within the expiry buffer', () => {
    state.setSession(response);

    vi.setSystemTime(start + 14 * 60000);

    expect(state.needsRefresh()).toBe(true);
  });

  it('should allow refresh after access token expiry', () => {
    state.setSession(response);

    vi.setSystemTime(start + 16 * 60000);

    expect(state.needsRefresh()).toBe(true);
    expect(state.getValidAccessToken()).toBeNull();
  });

  it('should not refresh without a session', () => {
    expect(state.needsRefresh()).toBe(false);
  });

  it('should clear authentication state', () => {
    state.setSession(response);
    state.clearSession();

    expect(state.hasSession()).toBe(false);
    expect(state.userId()).toBeNull();
    expect(state.role()).toBeNull();
    expect(state.expiresAt()).toBeNull();
    expect(state.sessionExpiresAt()).toBeNull();
    expect(state.getValidAccessToken()).toBeNull();
  });

  const invalidCases: {
    name: string;
    override: Partial<AuthResponse>;
  }[] = [
    {
      name: 'empty access token',
      override: { accessToken: '' },
    },
    {
      name: 'invalid user ID',
      override: { userId: 0 },
    },
    {
      name: 'fractional user ID',
      override: { userId: 1.5 },
    },
    {
      name: 'unsafe integer user ID',
      override: { userId: Number.MAX_SAFE_INTEGER + 1 },
    },
    {
      name: 'invalid role',
      override: {
        role: 'UNKNOWN' as AuthResponse['role'],
      },
    },
    {
      name: 'invalid access expiry',
      override: { expiresAt: 'invalid-date' },
    },
    {
      name: 'invalid session expiry',
      override: { sessionExpiresAt: 'invalid-date' },
    },
    {
      name: 'already expired access token',
      override: {
        expiresAt: new Date(start).toISOString(),
      },
    },
    {
      name: 'already expired session',
      override: {
        sessionExpiresAt: new Date(start).toISOString(),
      },
    },
    {
      name: 'access expiry beyond session expiry',
      override: {
        sessionExpiresAt: new Date(
          start + 60000,
        ).toISOString(),
      },
    },
  ];

  for (const test of invalidCases) {
    it(`should reject ${test.name}`, () => {
      state.setSession(response);

      expect(() => state.setSession({
        ...response,
        ...test.override,
      })).toThrow('Invalid authentication response');

      expect(state.hasSession()).toBe(false);
      expect(state.getValidAccessToken()).toBeNull();
    });
  }

  it('should not persist authentication in browser storage', () => {
    const localSpy = vi.spyOn(localStorage, 'setItem');
    const sessionSpy = vi.spyOn(sessionStorage, 'setItem');

    try {
      state.setSession(response);
      state.clearSession();

      expect(localSpy).not.toHaveBeenCalled();
      expect(sessionSpy).not.toHaveBeenCalled();
    } finally {
      localSpy.mockRestore();
      sessionSpy.mockRestore();
    }
  });
});
