import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { EMPTY } from 'rxjs';
import { AuthStateService } from '../../../../core/auth/auth-state.service';
import { AuthGenerationService } from '../../../../core/auth/auth-generation.service';
import { AuthTabSyncService } from '../../../../core/auth/auth-tab-sync.service';
import { AuthOperationLockService } from '../../../../core/auth/auth-operation-lock.service';

import { ChangePassword } from './change-password';

describe('ChangePassword', () => {
  let fixture: ComponentFixture<ChangePassword>;
  let component: ChangePassword;
  let http: HttpTestingController;

  const endpoint = '/api/auth/change-password';
  const currentPassword = 'Current Password 2026';
  const password = 'New Example Password 2026';

  let invalidated: (string | null)[];
  let state: AuthStateService;
  let failCleanup: boolean;

  beforeEach(async () => {
    invalidated = [];
    failCleanup = false;

    await TestBed.configureTestingModule({
      imports: [ChangePassword],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: AuthGenerationService,
          useValue: {
            capture: () => 'generation-1',
            isCurrent: (marker = 'generation-1') => marker === 'generation-1',
            invalidate: () => invalidated.push('generation-1'),
            clearLocal: () => {},
          },
        },
        { provide: AuthOperationLockService, useValue: { run: (op: () => Promise<unknown>) => op() } },
        {
          provide: AuthTabSyncService,
          useValue: {
            events$: EMPTY,
            publish: () => {
              if (failCleanup) throw new Error('Cleanup failed');
            },
          },
        },
      ],
    }).compileComponents();

    state = TestBed.inject(AuthStateService);
    state.setSession({
      userId: 1, role: 'EMPLOYEE', accessToken: 'mock-access-token',
      expiresAt: new Date(Date.now() + 900000).toISOString(),
      sessionExpiresAt: new Date(Date.now() + 28800000).toISOString(),
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ChangePassword);
    component = fixture.componentInstance;

    fixture.detectChanges();
  });

  afterEach(() => {
    http.verify();
  });

  function submit(
    current = currentPassword,
    next = password,
    confirm = next,
  ): void {
    component.form.setValue({
      currentPassword: current,
      password: next,
      confirmPassword: confirm,
    });

    component.onSubmit();
    fixture.detectChanges();
  }

  async function success(): Promise<void> {
    http.expectOne(endpoint).flush(null, {
      status: 204,
      statusText: 'No Content',
    });

    await vi.waitFor(() => expect(component.isLoading()).toBe(false));
    await fixture.whenStable();
    fixture.detectChanges();
  }

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('requires current password', () => {
    submit('');
    http.expectNone(endpoint);
  });

  it.each([0, 14, 129])(
    'rejects invalid password length %s',
    length => {
      submit(currentPassword, 'x'.repeat(length));
      http.expectNone(endpoint);
    },
  );

  it.each([15, 128])(
    'accepts password length %s',
    async length => {
      submit(currentPassword, 'x'.repeat(length));
      await success();

      expect(component.isSuccess()).toBe(true);
    },
  );

  it('counts Unicode code points', async () => {
    submit(currentPassword, '😀'.repeat(15));
    await success();

    expect(component.isSuccess()).toBe(true);
  });

  it('rejects mismatched confirmation', () => {
    submit(currentPassword, password, password + 'x');
    http.expectNone(endpoint);
  });

  it('requires an authenticated session', () => {
    state.clearSession();
    submit();

    http.expectNone(endpoint);
    expect(component.errorMessage()).not.toBe('');
  });

  it('sends only required fields without trimming', async () => {
    const current = ' Current Password 2026 ';
    const next = ' New Example Password 2026 ';

    submit(current, next);

    const request = http.expectOne(endpoint);

    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({
      currentPassword: current,
      password: next,
    });

    request.flush(null);
    await vi.waitFor(() => expect(component.isLoading()).toBe(false));
    await fixture.whenStable();
  });

  it('prevents duplicate submission', async () => {
    submit();

    expect(component.isLoading()).toBe(true);

    component.onSubmit();

    await success();
    expect(component.isLoading()).toBe(false);
  });

  it('invalidates the original session after success', async () => {
    submit();
    await success();

    expect(invalidated).toEqual(['generation-1']);
    expect(state.hasSession()).toBe(false);
    expect(component.isSuccess()).toBe(true);
  });

  it('clears all passwords after success', async () => {
    submit();
    await success();

    expect(component.form.getRawValue()).toEqual({
      currentPassword: '',
      password: '',
      confirmPassword: '',
    });
  });

  it('handles incorrect current password', async () => {
    submit();

    http.expectOne(endpoint).flush(
      { error: 'INVALID_CREDENTIALS' },
      { status: 401, statusText: 'Unauthorized' },
    );
    await vi.waitFor(() => expect(component.isLoading()).toBe(false));

    expect(component.isSuccess()).toBe(false);
    expect(component.form.enabled).toBe(true);
    expect(component.errorMessage()).not.toBe('');
    expect(invalidated).toEqual([]);
  });

  it('handles rejected new password', async () => {
    submit();

    http.expectOne(endpoint).flush(
      { error: 'PASSWORD_REJECTED' },
      { status: 400, statusText: 'Bad Request' },
    );
    await vi.waitFor(() => expect(component.isLoading()).toBe(false));

    expect(component.isSuccess()).toBe(false);
    expect(component.form.controls.password.value).toBe('');
    expect(invalidated).toEqual([]);
  });

  it('handles network failure without automatic retry', async () => {
    submit();

    http.expectOne(endpoint).error(
      new ProgressEvent('error')
    );
    await vi.waitFor(() => expect(component.isLoading()).toBe(false));

    expect(component.isLoading()).toBe(false);
    expect(component.errorMessage()).not.toBe('');
    http.expectNone(endpoint);
  });

  it('keeps success when browser session cleanup fails', async () => {
    failCleanup = true;

    submit();
    await success();

    expect(component.isSuccess()).toBe(true);
    expect(component.sessionWarning()).toBe(true);
  });

  it('toggles password visibility independently', () => {
    component.togglePassword('currentPassword');

    expect(component.visibility()).toEqual({
      currentPassword: true,
      password: false,
      confirmPassword: false,
    });

    component.togglePassword('password');

    expect(component.visibility().password).toBe(true);
    expect(component.visibility().confirmPassword).toBe(false);
  });
});
