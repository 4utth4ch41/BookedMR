import { Location } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';

import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';

import {
  ComponentFixture,
  TestBed,
} from '@angular/core/testing';

import {
  ActivatedRoute,
  convertToParamMap,
  provideRouter,
} from '@angular/router';

import { BehaviorSubject } from 'rxjs';
import { ResetPassword } from './reset-password';

describe('ResetPassword', () => {
  let fixture: ComponentFixture<ResetPassword>;
  let component: ResetPassword;
  let http: HttpTestingController;
  let params: BehaviorSubject<ReturnType<typeof convertToParamMap>>;

  const endpoint = '/api/auth/reset-password';
  const token = 'A'.repeat(43);
  const newToken = 'B'.repeat(42) + 'A';
  const password = 'Example Password 2026';

  beforeEach(async () => {
    params = new BehaviorSubject(
      convertToParamMap({ token })
    );

    await TestBed.configureTestingModule({
      imports: [ResetPassword],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: ActivatedRoute,
          useValue: {
            queryParamMap: params.asObservable(),
          },
        },
      ],
    }).compileComponents();

    http = TestBed.inject(HttpTestingController);

    fixture = TestBed.createComponent(ResetPassword);
    component = fixture.componentInstance;

    fixture.detectChanges();
    await fixture.whenStable();
  });

  afterEach(() => {
    http.verify();
  });

  function setToken(value: string | string[] | null) {
    params.next(
      convertToParamMap(
        value === null ? {} : { token: value }
      )
    );

    fixture.detectChanges();
  }

  function submit(
    value = password,
    confirmation = value,
  ) {
    component.form.setValue({
      password: value,
      confirmPassword: confirmation,
    });

    component.onSubmit();
    fixture.detectChanges();
  }

  function success() {
    http.expectOne(endpoint).flush(null, {
      status: 204,
      statusText: 'No Content',
    });

    fixture.detectChanges();
  }

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('accepts a token with the expected shape', () => {
    expect(component.hasToken()).toBe(true);
  });

  it('removes token from the browser URL', () => {
    const location = TestBed.inject(Location);

    expect(location.path()).not.toContain('token=');
  });

  it.each([
    null,
    '',
    'short-token',
    'A'.repeat(44),
    '!'.repeat(43),
    [token, newToken],
  ])('rejects missing or malformed token %s', value => {
    setToken(value);

    expect(component.hasToken()).toBe(false);

    submit();
    http.expectNone(endpoint);
  });

  it.each([0, 14, 129])(
    'rejects password length %s',
    length => {
      submit('x'.repeat(length));

      expect(component.form.invalid).toBe(true);
      http.expectNone(endpoint);
    },
  );

  it.each([15, 128])(
    'accepts password length %s',
    length => {
      submit('x'.repeat(length));

      const request = http.expectOne(endpoint);

      expect(request.request.body.password)
        .toBe('x'.repeat(length));

      request.flush(null);
    },
  );

  it('counts Unicode code points correctly', () => {
    const unicodePassword = '😀'.repeat(15);

    submit(unicodePassword);

    const request = http.expectOne(endpoint);

    expect(request.request.body.password)
      .toBe(unicodePassword);

    request.flush(null);
  });

  it('rejects mismatched confirmation', () => {
    submit(password, password + 'x');

    expect(component.form.hasError('passwordMismatch'))
      .toBe(true);

    http.expectNone(endpoint);
  });

  it('preserves password whitespace and case', () => {
    const value = '  My Password ABC  ';

    submit(value);

    const request = http.expectOne(endpoint);

    expect(request.request.method).toBe('POST');
    expect(request.request.withCredentials).toBe(true);

    expect(request.request.body).toEqual({
      token,
      password: value,
    });

    request.flush(null);
  });

  it('prevents duplicate submission', () => {
    submit();

    expect(component.isLoading()).toBe(true);
    expect(component.form.disabled).toBe(true);

    component.onSubmit();

    success();

    expect(component.isLoading()).toBe(false);
  });

  it('clears credentials and token after success', () => {
    submit();
    success();

    expect(component.isSuccess()).toBe(true);
    expect(component.hasToken()).toBe(false);
    expect(component.form.controls.password.value).toBe('');
    expect(component.form.controls.confirmPassword.value).toBe('');

    expect(fixture.nativeElement.textContent)
      .toContain('ตั้งรหัสผ่านใหม่สำเร็จ');

    component.onSubmit();
    http.expectNone(endpoint);
  });

  it('rejects an invalid or expired token', () => {
    submit();

    http.expectOne(endpoint).flush(
      { error: 'INVALID_TOKEN' },
      { status: 400, statusText: 'Bad Request' },
    );

    fixture.detectChanges();

    expect(component.hasToken()).toBe(false);
    expect(component.isSuccess()).toBe(false);
    expect(component.errorMessage()).toContain('หมดอายุ');
    expect(component.isLoading()).toBe(false);

    submit();
    http.expectNone(endpoint);
  });

  it('allows retry after password rejection', () => {
    submit();

    http.expectOne(endpoint).flush(
      { error: 'PASSWORD_REJECTED' },
      { status: 400, statusText: 'Bad Request' },
    );

    expect(component.hasToken()).toBe(true);
    expect(component.isLoading()).toBe(false);
    expect(component.form.enabled).toBe(true);

    expect(component.errorMessage())
      .toContain('รหัสผ่านไม่ผ่านเงื่อนไข');

    submit('Another Password 2026');
    success();

    expect(component.isSuccess()).toBe(true);
  });

  it('handles service unavailability', () => {
    submit();

    http.expectOne(endpoint).flush(
      { error: 'UNAVAILABLE' },
      { status: 503, statusText: 'Service Unavailable' },
    );

    expect(component.isSuccess()).toBe(false);
    expect(component.isLoading()).toBe(false);
    expect(component.hasToken()).toBe(true);

    expect(component.errorMessage())
      .toContain('ไม่พร้อมให้บริการ');
  });

  it('handles network errors', () => {
    submit();

    http.expectOne(endpoint).error(
      new ProgressEvent('error')
    );

    expect(component.isLoading()).toBe(false);
    expect(component.isSuccess()).toBe(false);

    expect(component.errorMessage())
      .toContain('ไม่สามารถเชื่อมต่อระบบได้');
  });

  it('handles a new token in the same component', () => {
    setToken(newToken);
    submit();

    const request = http.expectOne(endpoint);

    expect(request.request.body.token).toBe(newToken);

    request.flush(null);
  });

  it('ignores success from a previous token', () => {
    submit();

    const previous = http.expectOne(endpoint);

    setToken(newToken);

    previous.flush(null);

    expect(component.isSuccess()).toBe(false);
    expect(component.hasToken()).toBe(true);

    submit();

    const current = http.expectOne(endpoint);

    expect(current.request.body.token).toBe(newToken);

    current.flush(null);

    expect(component.isSuccess()).toBe(true);
  });

  it('ignores errors from a previous token', () => {
    submit();

    const previous = http.expectOne(endpoint);

    setToken(newToken);

    previous.flush(
      { error: 'INVALID_TOKEN' },
      { status: 400, statusText: 'Bad Request' },
    );

    expect(component.hasToken()).toBe(true);
    expect(component.errorMessage()).toBe('');
    expect(component.isLoading()).toBe(false);
  });

  it('toggles password visibility independently', () => {
    component.togglePassword();

    expect(component.showPassword()).toBe(true);
    expect(component.showConfirmPassword()).toBe(false);

    component.toggleConfirmPassword();

    expect(component.showConfirmPassword()).toBe(true);

    component.togglePassword();

    expect(component.showPassword()).toBe(false);
    expect(component.showConfirmPassword()).toBe(true);
  });

  it('offers a new recovery link when token is missing', () => {
    setToken(null);

    const link = fixture.nativeElement.querySelector(
      'a[href="/forgot-password"]'
    );

    expect(link).toBeTruthy();
  });

  it('informs the user about session revocation', () => {
    submit();
    success();

    expect(fixture.nativeElement.textContent)
      .toContain('ระบบได้ยกเลิก Session เดิมของบัญชีนี้แล้ว');
  });

  it('clears passwords after a failed request', () => {
    submit();

    http.expectOne(endpoint).flush(
      { error: 'PASSWORD_REJECTED' },
      { status: 400, statusText: 'Bad Request' },
    );

    expect(component.form.controls.password.value)
      .toBe('');

    expect(component.form.controls.confirmPassword.value)
      .toBe('');

    expect(component.hasToken()).toBe(true);
  });
});
