import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';

import {
  ActivatedRoute,
  Router,
  convertToParamMap,
  provideRouter,
} from '@angular/router';

import { Subject, of, throwError } from 'rxjs';
import { vi } from 'vitest';

import { Login } from './login';
import { AuthService } from '../../../../core/auth/auth.service';
import { AuthResponse } from '../../../../core/auth/models/auth.models';

describe('Login', () => {
  let fixture: ComponentFixture<Login>;
  let root: HTMLElement;
  let router: Router;

  const auth = {
    login: vi.fn(),
    notice: () => '',
    isAdmin: vi.fn(),
  };

  const route = {
    snapshot: {
      queryParamMap: convertToParamMap({}),
    },
  };

  const response: AuthResponse = {
    accessToken: 'mock-access-token',
    expiresAt: '2099-01-01T00:15:00Z',
    sessionExpiresAt: '2099-01-01T08:00:00Z',
    userId: 1,
    role: 'ADMIN',
  };

  function username(): HTMLInputElement {
    return root.querySelector<HTMLInputElement>('#username')!;
  }

  function password(): HTMLInputElement {
    return root.querySelector<HTMLInputElement>('#password')!;
  }

  function submitButton(): HTMLButtonElement {
    return root.querySelector<HTMLButtonElement>(
      'button[type="submit"]'
    )!;
  }

  function toggleButton(): HTMLButtonElement {
    return root.querySelector<HTMLButtonElement>(
      'button[type="button"]'
    )!;
  }

  function setInput(
    input: HTMLInputElement,
    value: string,
  ): void {
    input.value = value;
    input.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();
  }

  function fillForm(
    usernameValue = 'Employee.01',
    passwordValue = 'MockPassword123!',
  ): void {
    setInput(username(), usernameValue);
    setInput(password(), passwordValue);
  }

  function submit(): void {
    root.querySelector('form')!.dispatchEvent(
      new Event('submit', {
        bubbles: true,
        cancelable: true,
      }),
    );

    fixture.detectChanges();
  }

  beforeEach(async () => {
    auth.login.mockReset();
    auth.isAdmin.mockReset();

    auth.login.mockReturnValue(of(response));
    auth.isAdmin.mockReturnValue(true);

    route.snapshot.queryParamMap = convertToParamMap({});

    await TestBed.configureTestingModule({
      imports: [Login],
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: auth },
        { provide: ActivatedRoute, useValue: route },
      ],
    }).compileComponents();

    router = TestBed.inject(Router);

    vi.spyOn(router, 'navigateByUrl')
      .mockResolvedValue(true);

    fixture = TestBed.createComponent(Login);
    root = fixture.nativeElement as HTMLElement;

    fixture.detectChanges();
    await fixture.whenStable();
  });

  // Component & Validation

  it('should create', () => {
    expect(fixture.componentInstance).toBeTruthy();
  });

  it('should render username and password fields', () => {
    expect(username().type).toBe('text');
    expect(username().autocomplete).toBe('username');
    expect(root.querySelector('#email')).toBeNull();
    expect(password().type).toBe('password');
    expect(submitButton()).toBeTruthy();
  });

  it('should reject an empty form', () => {
    submit();

    expect(auth.login).not.toHaveBeenCalled();
    expect(root.querySelector('#username-error')?.textContent)
      .toContain('กรุณากรอกชื่อผู้ใช้');
    expect(root.querySelector('#password-error')?.textContent)
      .toContain('กรุณากรอกรหัสผ่าน');
  });

  it('should reject an invalid username', () => {
    fillForm('employee@example.com');
    submit();

    expect(auth.login).not.toHaveBeenCalled();
    expect(root.querySelector('#username-error')?.textContent)
      .toContain('ชื่อผู้ใช้ต้องมี 3–30 ตัวอักษร');
  });

  it('should reject an empty password', () => {
    fillForm('Employee.01', '');
    submit();

    expect(auth.login).not.toHaveBeenCalled();
    expect(root.querySelector('#password-error')).toBeTruthy();
  });

  it('should toggle password visibility', () => {
    toggleButton().click();
    fixture.detectChanges();

    expect(password().type).toBe('text');

    toggleButton().click();
    fixture.detectChanges();

    expect(password().type).toBe('password');
  });

  // Authentication & Loading

  it('should submit the correct credentials', () => {
    fillForm();
    submit();

    expect(auth.login).toHaveBeenCalledExactlyOnceWith({
      username: 'Employee.01',
      password: 'MockPassword123!',
    });
  });

  it('should preserve password whitespace and case', () => {
    const value = '  MockPasswordABC!  ';

    fillForm('Employee.01', value);
    submit();

    expect(auth.login).toHaveBeenCalledExactlyOnceWith({
      username: 'Employee.01',
      password: value,
    });
  });

  it('should display loading while authentication is pending', () => {
    auth.login.mockReturnValue(new Subject<AuthResponse>());

    fillForm();
    submit();

    expect(submitButton().textContent)
      .toContain('กำลังเข้าสู่ระบบ...');

    expect(root.querySelector('form')?.getAttribute('aria-busy'))
      .toBe('true');

    expect(submitButton().disabled).toBe(true);
  });

  it('should disable the form while authentication is pending', () => {
    auth.login.mockReturnValue(new Subject<AuthResponse>());

    fillForm();
    submit();

    expect(username().disabled).toBe(true);
    expect(password().disabled).toBe(true);
    expect(toggleButton().disabled).toBe(true);
  });

  it('should prevent duplicate submissions', () => {
    auth.login.mockReturnValue(new Subject<AuthResponse>());

    fillForm();
    submit();
    submit();
    submit();

    expect(auth.login).toHaveBeenCalledTimes(1);
  });

  it('should keep loading active during navigation', async () => {
    let finishNavigation!: (value: boolean) => void;

    vi.mocked(router.navigateByUrl).mockReturnValue(
      new Promise<boolean>(resolve => {
        finishNavigation = resolve;
      }),
    );

    fillForm();
    submit();

    expect(submitButton().disabled).toBe(true);

    submit();

    expect(auth.login).toHaveBeenCalledTimes(1);

    finishNavigation(true);

    await vi.waitFor(() => {
      fixture.detectChanges();

      expect(submitButton().disabled).toBe(false);
    });
  });

  it('should restore the form after successful authentication', async () => {
    fillForm();
    submit();

    await vi.waitFor(() => {
      fixture.detectChanges();

      expect(username().disabled).toBe(false);
      expect(password().disabled).toBe(false);
      expect(submitButton().disabled).toBe(false);
      expect(password().value).toBe('');
    });
  });

  // Error Handling

  it('should display a safe Thai authentication error', () => {
    auth.login.mockReturnValue(
      throwError(() => new HttpErrorResponse({
        status: 401,
        error: { error: 'INVALID_CREDENTIALS' },
      })),
    );

    fillForm();
    submit();

    expect(root.querySelector('[role="alert"]')?.textContent)
      .toContain('ไม่สามารถเข้าสู่ระบบได้ กรุณาตรวจสอบข้อมูล');

    expect(router.navigateByUrl).not.toHaveBeenCalled();
  });

  it('should display a network error', () => {
    auth.login.mockReturnValue(
      throwError(() => new HttpErrorResponse({
        status: 0,
      })),
    );

    fillForm();
    submit();

    expect(root.querySelector('[role="alert"]')?.textContent)
      .toContain('ไม่สามารถเชื่อมต่อระบบได้');
  });

  it('should clear the password but retain the username on failure', () => {
    auth.login.mockReturnValue(
      throwError(() => new HttpErrorResponse({
        status: 401,
      })),
    );

    fillForm();
    submit();

    expect(password().value).toBe('');
    expect(username().value).toBe('Employee.01');
  });

  it('should restore controls after authentication fails', () => {
    auth.login.mockReturnValue(
      throwError(() => new HttpErrorResponse({
        status: 503,
      })),
    );

    fillForm();
    submit();

    expect(username().disabled).toBe(false);
    expect(password().disabled).toBe(false);
    expect(submitButton().disabled).toBe(false);
  });

  it('should not retry a failed authentication automatically', () => {
    auth.login.mockReturnValue(
      throwError(() => new HttpErrorResponse({
        status: 401,
      })),
    );

    fillForm();
    submit();

    expect(auth.login).toHaveBeenCalledTimes(1);
  });

  // Navigation & Security

  it('should navigate to home after successful login', () => {
    fillForm();
    submit();

    expect(router.navigateByUrl).toHaveBeenCalledWith(
      '/home',
      { replaceUrl: true },
    );
  });

  it('should navigate to an allowed return URL', () => {
    route.snapshot.queryParamMap = convertToParamMap({
      returnUrl: '/my-bookings',
    });

    fillForm();
    submit();

    expect(router.navigateByUrl).toHaveBeenCalledWith(
      '/my-bookings',
      { replaceUrl: true },
    );
  });

  it.each([
    'https://example.com',
    '//example.com',
    '/unknown',
    '/login',
    '/schedule?returnUrl=/home',
    '/schedule?date=2026-12-23',
    '/%2Fexample.com',
  ])('should reject unsafe or unsupported return URL: %s', target => {
    route.snapshot.queryParamMap = convertToParamMap({
      returnUrl: target,
    });

    fillForm();
    submit();

    expect(router.navigateByUrl).toHaveBeenCalledWith(
      '/home',
      { replaceUrl: true },
    );
  });

  it('should reject multiple return URLs', () => {
    route.snapshot.queryParamMap = convertToParamMap({
      returnUrl: ['/schedule', '/my-bookings'],
    });

    fillForm();
    submit();

    expect(router.navigateByUrl).toHaveBeenCalledWith(
      '/home',
      { replaceUrl: true },
    );
  });

  it('should not navigate an employee to the admin page', () => {
    auth.isAdmin.mockReturnValue(false);

    route.snapshot.queryParamMap = convertToParamMap({
      returnUrl: '/admin/invitations',
    });

    fillForm();
    submit();

    expect(router.navigateByUrl).toHaveBeenCalledWith(
      '/home',
      { replaceUrl: true },
    );
  });

  it('should allow an admin return URL', () => {
    route.snapshot.queryParamMap = convertToParamMap({
      returnUrl: '/admin/invitations',
    });

    fillForm();
    submit();

    expect(router.navigateByUrl).toHaveBeenCalledWith(
      '/admin/invitations',
      { replaceUrl: true },
    );
  });

  it('should fall back to home when navigation returns false', async () => {
    route.snapshot.queryParamMap = convertToParamMap({
      returnUrl: '/schedule',
    });

    vi.mocked(router.navigateByUrl)
      .mockResolvedValueOnce(false)
      .mockResolvedValueOnce(true);

    fillForm();
    submit();

    await fixture.whenStable();

    expect(router.navigateByUrl).toHaveBeenNthCalledWith(
      1, '/schedule', { replaceUrl: true },
    );

    expect(router.navigateByUrl).toHaveBeenNthCalledWith(
      2, '/home', { replaceUrl: true },
    );
  });

  it('should handle navigation errors', async () => {
    vi.mocked(router.navigateByUrl)
      .mockRejectedValueOnce(new Error('Navigation failed'));

    fillForm();
    submit();

    await fixture.whenStable();
    fixture.detectChanges();

    expect(root.querySelector('[role="alert"]')?.textContent)
      .toContain('ไม่สามารถเปิดหน้าถัดไปได้');
  });

  it('should not navigate after the component is destroyed', () => {
    const pending = new Subject<AuthResponse>();

    auth.login.mockReturnValue(pending);

    fillForm();
    submit();

    fixture.destroy();

    pending.next(response);
    pending.complete();

    expect(router.navigateByUrl).not.toHaveBeenCalled();
  });

  it.each(['ab', 'x'.repeat(31), ' user', 'user ', 'first last', 'a+b', 'ชื่อ', 'abK'])(
    'rejects invalid username %s without trimming or submitting',
    value => {
      fillForm(value);
      submit();
      expect(auth.login).not.toHaveBeenCalled();
      expect(username().getAttribute('aria-invalid')).toBe('true');
      expect(username().getAttribute('aria-describedby')).toBe('username-error');
    },
  );

  it.each(['A_1', 'a.-' + 'z'.repeat(27), 'admin'])(
    'submits the username %s without an email field',
    value => {
      fillForm(value);
      submit();
      expect(auth.login).toHaveBeenCalledExactlyOnceWith({
        username: value,
        password: expect.any(String),
      });
    },
  );
});
