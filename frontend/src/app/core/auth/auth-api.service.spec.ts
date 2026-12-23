import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { Observable } from 'rxjs';

import { AuthApiService } from './auth-api.service';
import {
  AuthResponse,
  InvitationRequest,
} from './models/auth.models';

describe('AuthApiService', () => {
  let service: AuthApiService;
  let http: HttpTestingController;

  const login = {
    username: 'Employee.01',
    password: 'test-password-only',
  };

  const invitation: InvitationRequest = {
    username: login.username,
    email: 'employee@example.test',
    firstName: 'Test',
    lastName: 'Employee',
    role: 'EMPLOYEE',
  };

  const authResponse: AuthResponse = {
    accessToken: 'mock-access-token',
    expiresAt: '2099-01-01T00:15:00Z',
    sessionExpiresAt: '2099-01-01T08:00:00Z',
    userId: 1,
    role: 'EMPLOYEE',
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });

    service = TestBed.inject(AuthApiService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
  });

  interface ApiCase {
    name: string;
    method: string;
    path: string;
    call: () => Observable<unknown>;
    body: unknown;
    response: unknown;
    status: number;
  }

  const cases: ApiCase[] = [
    {
      name: 'get CSRF token',
      method: 'GET',
      path: '/csrf',
      call: () => service.getCsrfToken(),
      body: null,
      response: { token: 'mock-csrf-token' },
      status: 200,
    },
    {
      name: 'login',
      method: 'POST',
      path: '/login',
      call: () => service.login(login),
      body: login,
      response: authResponse,
      status: 200,
    },
    {
      name: 'refresh',
      method: 'POST',
      path: '/refresh',
      call: () => service.refresh(),
      body: null,
      response: authResponse,
      status: 200,
    },
    {
      name: 'logout',
      method: 'POST',
      path: '/logout',
      call: () => service.logout(),
      body: null,
      response: null,
      status: 204,
    },
    {
      name: 'activate account',
      method: 'POST',
      path: '/activate',
      call: () => service.activate({
        token: 'mock-token',
        password: login.password,
      }),
      body: {
        token: 'mock-token',
        password: login.password,
      },
      response: null,
      status: 204,
    },
    {
      name: 'forgot password',
      method: 'POST',
      path: '/forgot-password',
      call: () => service.forgotPassword({
        email: invitation.email,
      }),
      body: { email: invitation.email },
      response: null,
      status: 202,
    },
    {
      name: 'reset password',
      method: 'POST',
      path: '/reset-password',
      call: () => service.resetPassword({
        token: 'mock-token',
        password: login.password,
      }),
      body: {
        token: 'mock-token',
        password: login.password,
      },
      response: null,
      status: 204,
    },
    {
      name: 'change password',
      method: 'POST',
      path: '/change-password',
      call: () => service.changePassword({
        currentPassword: 'old-test-password',
        password: login.password,
      }),
      body: {
        currentPassword: 'old-test-password',
        password: login.password,
      },
      response: null,
      status: 204,
    },
    {
      name: 'invite user',
      method: 'POST',
      path: '/admin/invitations',
      call: () => service.inviteUser(invitation),
      body: invitation,
      response: { userId: 2 },
      status: 201,
    },
    {
      name: 'resend invitation',
      method: 'POST',
      path: '/admin/invitations/2/resend',
      call: () => service.resendInvitation(2),
      body: null,
      response: null,
      status: 204,
    },
    {
      name: 'unlock user',
      method: 'POST',
      path: '/admin/users/2/unlock',
      call: () => service.unlockUser(2),
      body: null,
      response: null,
      status: 204,
    },
  ];

  for (const test of cases) {
    it(`should ${test.name} using the API contract`, () => {
      let result: unknown = undefined;

      test.call().subscribe(value => {
        result = value;
      });

      const request = http.expectOne(
        `/api/auth${test.path}`,
      );

      expect(request.request.method).toBe(test.method);
      expect(request.request.body).toEqual(test.body);
      expect(request.request.withCredentials).toBe(true);

      request.flush(test.response as any, {
        status: test.status,
        statusText: 'Test response',
      });

      expect(result).toEqual(test.response);
    });
  }

  it('should propagate backend authentication errors', () => {
    let receivedStatus: number | undefined;

    service.login(login).subscribe({
      next: () => {
        throw new Error('Expected login failure');
      },
      error: error => {
        receivedStatus = error.status;
      },
    });

    http.expectOne('/api/auth/login').flush(
      { error: 'INVALID_CREDENTIALS' },
      { status: 401, statusText: 'Unauthorized' },
    );

    expect(receivedStatus).toBe(401);
  });
});
