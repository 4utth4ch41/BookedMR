import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';

import { CsrfTokenService } from './csrf-token.service';

describe('CsrfTokenService', () => {
  let service: CsrfTokenService;
  let http: HttpTestingController;

  const url = '/api/auth/csrf';

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });

    service = TestBed.inject(CsrfTokenService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
  });

  it('should fetch a CSRF token', () => {
    let token: string | undefined;

    service.getToken().subscribe(value => {
      token = value;
    });

    http.expectOne(url).flush({
      token: 'mock-csrf-token',
    });

    expect(token).toBe('mock-csrf-token');
  });

  it('should not request a token before subscription', () => {
    service.getToken();

    http.expectNone(url);
  });

  it('should reuse the cached token', () => {
    service.getToken().subscribe();

    http.expectOne(url).flush({
      token: 'cached-token',
    });

    let result: string | undefined;

    service.getToken().subscribe(value => {
      result = value;
    });

    http.expectNone(url);
    expect(result).toBe('cached-token');
  });

  it('should share concurrent requests', () => {
    const results: string[] = [];

    service.getToken().subscribe(value => {
      results.push(value);
    });

    service.getToken().subscribe(value => {
      results.push(value);
    });

    http.expectOne(url).flush({
      token: 'shared-token',
    });

    expect(results).toEqual([
      'shared-token',
      'shared-token',
    ]);
  });

  it('should fetch a new token after clearing the cache', () => {
    service.getToken().subscribe();

    http.expectOne(url).flush({
      token: 'old-token',
    });

    service.clearToken();

    let result: string | undefined;

    service.getToken().subscribe(value => {
      result = value;
    });

    http.expectOne(url).flush({
      token: 'new-token',
    });

    expect(result).toBe('new-token');
  });

  it('should recover after a failed HTTP request', () => {
    let status: number | undefined;

    service.getToken().subscribe({
      error: error => {
        status = error.status;
      },
    });

    http.expectOne(url).flush(
      { error: 'UNAVAILABLE' },
      { status: 503, statusText: 'Unavailable' },
    );

    expect(status).toBe(503);

    let result: string | undefined;

    service.getToken().subscribe(value => {
      result = value;
    });

    http.expectOne(url).flush({
      token: 'recovered-token',
    });

    expect(result).toBe('recovered-token');
  });

  for (const invalid of ['', '   ', null, 123]) {
    it(`should reject invalid token ${JSON.stringify(invalid)}`, () => {
      let receivedError: Error | undefined;

      service.getToken().subscribe({
        error: error => {
          receivedError = error;
        },
      });

      http.expectOne(url).flush({
        token: invalid,
      });

      expect(receivedError?.message)
        .toBe('Invalid CSRF response');
    });
  }

  it('should reject a stale response after clearing the token', () => {
    let receivedError: Error | undefined;

    service.getToken().subscribe({
      error: error => {
        receivedError = error;
      },
    });

    const oldRequest = http.expectOne(url);

    service.clearToken();

    let result: string | undefined;

    service.getToken().subscribe(value => {
      result = value;
    });

    const newRequest = http.expectOne(url);

    oldRequest.flush({
      token: 'stale-token',
    });

    expect(receivedError?.message)
      .toBe('CSRF request invalidated');

    newRequest.flush({
      token: 'fresh-token',
    });

    expect(result).toBe('fresh-token');

    service.getToken().subscribe(value => {
      expect(value).toBe('fresh-token');
    });

    http.expectNone(url);
  });
});
