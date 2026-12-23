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
});
