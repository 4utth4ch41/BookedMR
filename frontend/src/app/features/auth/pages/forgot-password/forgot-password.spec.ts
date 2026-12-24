import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';

import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';

import { provideRouter } from '@angular/router';
import { ForgotPassword } from './forgot-password';

describe('ForgotPassword', () => {
  let fixture: ComponentFixture<ForgotPassword>;
  let component: ForgotPassword;
  let http: HttpTestingController;

  const endpoint = '/api/auth/forgot-password';
  const email = 'employee@example.org';

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ForgotPassword],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ForgotPassword);
    component = fixture.componentInstance;

    fixture.detectChanges();
    await fixture.whenStable();
  });

  afterEach(() => {
    http.verify();
  });

  function submit(value = email): void {
    component.form.controls.email.setValue(value);
    component.onSubmit();
    fixture.detectChanges();
  }

  function acceptRequest(): void {
    http.expectOne(endpoint).flush(null, {
      status: 202,
      statusText: 'Accepted',
    });

    fixture.detectChanges();
  }

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it.each([
    '',
    'invalid-email',
    'employee@',
    '@example.org',
    'a'.repeat(255) + '@example.org',
  ])('rejects invalid email %s', value => {
    submit(value);

    expect(component.form.invalid).toBe(true);
    http.expectNone(endpoint);
  });

  it('sends the expected recovery request', () => {
    submit();

    const request = http.expectOne(endpoint);

    expect(request.request.method).toBe('POST');
    expect(request.request.withCredentials).toBe(true);
    expect(request.request.body).toEqual({ email });

    request.flush(null, {
      status: 202,
      statusText: 'Accepted',
    });
  });

  it('prevents duplicate requests while loading', () => {
    submit();

    expect(component.isLoading()).toBe(true);
    expect(component.form.disabled).toBe(true);

    component.onSubmit();

    acceptRequest();

    expect(component.isLoading()).toBe(false);
  });

  it('shows a generic success response', () => {
    submit();
    acceptRequest();

    expect(component.isSuccess()).toBe(true);

    expect(fixture.nativeElement.textContent)
      .toContain('หากอีเมลนี้ตรงกับบัญชี');

    expect(component.form.controls.email.value)
      .toBe('');

    component.onSubmit();
    http.expectNone(endpoint);
  });

  it('handles service unavailability', () => {
    submit();

    http.expectOne(endpoint).flush(
      { error: 'UNAVAILABLE' },
      {
        status: 503,
        statusText: 'Service Unavailable',
      },
    );

    expect(component.isSuccess()).toBe(false);
    expect(component.isLoading()).toBe(false);
    expect(component.form.enabled).toBe(true);
    expect(component.errorMessage()).not.toBe('');
  });

  it('handles network failure without automatic retry', () => {
    submit();

    http.expectOne(endpoint).error(
      new ProgressEvent('error')
    );

    expect(component.isSuccess()).toBe(false);
    expect(component.isLoading()).toBe(false);
    expect(component.form.enabled).toBe(true);
    expect(component.errorMessage()).not.toBe('');

    http.expectNone(endpoint);
  });

  it('allows a manual retry after failure', () => {
    submit();

    http.expectOne(endpoint).flush(
      { error: 'UNAVAILABLE' },
      {
        status: 503,
        statusText: 'Service Unavailable',
      },
    );

    submit();
    acceptRequest();

    expect(component.isSuccess()).toBe(true);
    expect(component.errorMessage()).toBe('');
  });
});
