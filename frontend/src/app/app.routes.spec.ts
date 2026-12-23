import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from './app.routes';

describe('Application Routing', () => {
  beforeAll(async () => {
    await import('./layouts/auth-layout/auth-layout');
    await import('./layouts/main-layout/main-layout');
    await import('./features/auth/pages/login/login');
  }, 60000);

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      providers: [provideRouter(routes)],
    }).compileComponents();
  });

  it('should redirect the root URL to login', async () => {
    const harness = await RouterTestingHarness.create();

    await harness.navigateByUrl('/');

    expect(TestBed.inject(Router).url).toBe('/login');
  });

  const authPages = [
    ['/login', 'เข้าสู่ระบบ'],
    ['/activate', 'เปิดใช้งานบัญชี'],
    ['/forgot-password', 'ลืมรหัสผ่าน'],
    ['/reset-password', 'ตั้งรหัสผ่านใหม่'],
  ];

  for (const [url, heading] of authPages) {
    it(`should render ${url} inside AuthLayout`, async () => {
      const harness = await RouterTestingHarness.create();

      await harness.navigateByUrl(url);

      const element = harness.routeNativeElement;

      expect(element?.tagName.toLowerCase())
        .toBe('app-auth-layout');

      expect(element?.querySelector('h1')?.textContent)
        .toContain(heading);
    });
  }

  const mainPages = [
    ['/home', 'ระบบจองห้องประชุม'],
    ['/schedule', 'ตารางการจอง'],
    ['/my-bookings', 'การจองของฉัน'],
    ['/change-password', 'เปลี่ยนรหัสผ่าน'],
    ['/admin/invitations', 'เชิญผู้ใช้งาน'],
  ];

  for (const [url, heading] of mainPages) {
    it(`should render ${url} inside MainLayout`, async () => {
      const harness = await RouterTestingHarness.create();

      await harness.navigateByUrl(url);

      const element = harness.routeNativeElement;

      expect(element?.tagName.toLowerCase())
        .toBe('app-main-layout');

      expect(element?.querySelector('h1')?.textContent)
        .toContain(heading);
    });
  }

  it('should redirect unknown URLs to login', async () => {
    await RouterTestingHarness.create('/unknown-page');

    expect(TestBed.inject(Router).url).toBe('/login');
  });

  it('should highlight the active navigation link', async () => {
    const harness = await RouterTestingHarness.create();

    await harness.navigateByUrl('/schedule');

    const activeLink =
      harness.routeNativeElement?.querySelector(
        'nav a[aria-current="page"]'
      );

    expect(activeLink?.getAttribute('href'))
      .toBe('/schedule');
  });

  it('should navigate and close the mobile menu after selecting a link', async () => {
    const harness = await RouterTestingHarness.create();

    await harness.navigateByUrl('/home');

    const element = harness.routeNativeElement!;

    const button = element.querySelector(
      'button[aria-controls="mobile-navigation"]'
    ) as HTMLButtonElement;

    button.click();
    harness.detectChanges();

    expect(button.getAttribute('aria-expanded'))
      .toBe('true');

    const link = element.querySelector(
      '#mobile-navigation a[href="/schedule"]'
    ) as HTMLAnchorElement;

    link.click();

    await harness.fixture.whenStable();
    harness.detectChanges();

    expect(TestBed.inject(Router).url)
      .toBe('/schedule');

    expect(button.getAttribute('aria-expanded'))
      .toBe('false');
  });
});
