import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { AuthOperationLockService } from './core/auth/auth-operation-lock.service';
import { AuthTabSyncService } from './core/auth/auth-tab-sync.service';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from './app.routes';
import { AuthGenerationService } from './core/auth/auth-generation.service';
import { AuthStateService } from './core/auth/auth-state.service';
import { UserRole } from './core/auth/models/auth.models';

describe('Application Routing', () => {
  let currentGeneration: boolean;

  function signIn(role: UserRole) {
    currentGeneration = true;
    const now = Date.now();
    TestBed.inject(AuthStateService).setSession({
      userId: 1,
      role,
      accessToken: 'mock-access-token',
      expiresAt: new Date(now + 15 * 60000).toISOString(),
      sessionExpiresAt: new Date(now + 8 * 60 * 60000).toISOString(),
    });
  }

  beforeAll(async () => {
    await import('./layouts/auth-layout/auth-layout');
    await import('./layouts/main-layout/main-layout');
    await import('./features/auth/pages/login/login');
  }, 60000);

  beforeEach(async () => {
    currentGeneration = false;
    await TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: AuthGenerationService,
          useValue: {
            capture: () => currentGeneration ? 'test' : null,
            isCurrent: () => currentGeneration,
            invalidate: () => currentGeneration = false,
            clearLocal: () => currentGeneration = false,
          },
        },
      ],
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
      signIn('ADMIN');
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
    signIn('EMPLOYEE');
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
    signIn('EMPLOYEE');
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

  for (const [url] of mainPages) {
    it(`redirects guests from ${url} to login with the original destination`, async () => {
      const harness = await RouterTestingHarness.create(url);
      const router = TestBed.inject(Router);
      expect(router.url).toBe('/login?returnUrl=' + encodeURIComponent(url));
      expect(harness.routeNativeElement?.tagName.toLowerCase()).toBe('app-auth-layout');
    });

    if (url !== '/admin/invitations') {
      it(`allows employees to open ${url}`, async () => {
        signIn('EMPLOYEE');
        const harness = await RouterTestingHarness.create(url);
        expect(TestBed.inject(Router).url).toBe(url);
        expect(harness.routeNativeElement?.tagName.toLowerCase()).toBe('app-main-layout');
      });
    }
  }

  it('redirects an employee from invitations to home without a loop', async () => {
    signIn('EMPLOYEE');
    const harness = await RouterTestingHarness.create('/admin/invitations');
    expect(TestBed.inject(Router).url).toBe('/home');
    expect(harness.routeNativeElement?.querySelector('h1')?.textContent)
      .toContain('ระบบจองห้องประชุม');
  });

  it('allows admin navigation to the lazy invitations page and preserves its title', async () => {
    signIn('ADMIN');
    const harness = await RouterTestingHarness.create('/home');
    await harness.navigateByUrl('/admin/invitations');
    const router = TestBed.inject(Router);
    expect(router.url).toBe('/admin/invitations');
    expect(router.routerState.snapshot.root.firstChild?.firstChild?.title)
      .toBe('เชิญผู้ใช้งาน | BookedMR');
  });

  for (const role of ['EMPLOYEE', 'ADMIN'] as const) {
    it(`sends ${role} from login, root and fallback to home`, async () => {
      signIn(role);
      const harness = await RouterTestingHarness.create();
      for (const url of ['/login?returnUrl=%2Fschedule', '/', '/unknown-page']) {
        await harness.navigateByUrl(url);
        expect(TestBed.inject(Router).url).toBe('/home');
      }
    });

    it(`keeps public account links accessible to ${role}`, async () => {
      signIn(role);
      const harness = await RouterTestingHarness.create();
      for (const url of ['/activate?token=fixture', '/forgot-password', '/reset-password?token=fixture']) {
        await harness.navigateByUrl(url);
        expect(TestBed.inject(Router).url).toBe(url);
        expect(harness.routeNativeElement?.tagName.toLowerCase()).toBe('app-auth-layout');
      }
    });
  }

  it('rechecks generation when only the query changes within a protected page', async () => {
    signIn('EMPLOYEE');
    const harness = await RouterTestingHarness.create('/schedule?day=1');
    currentGeneration = false;
    await harness.navigateByUrl('/schedule?day=2');
    expect(TestBed.inject(Router).url).toBe('/login?returnUrl=%2Fschedule%3Fday%3D2');
  });

  it('redirects an expired admin to login even inside the existing main layout', async () => {
    signIn('ADMIN');
    const harness = await RouterTestingHarness.create('/home');
    vi.spyOn(TestBed.inject(AuthStateService), 'isSessionExpired').mockReturnValue(true);
    await harness.navigateByUrl('/admin/invitations');
    expect(TestBed.inject(Router).url).toBe('/login?returnUrl=%2Fadmin%2Finvitations');
  });

  it('preserves the query and fragment of a safe protected destination', async () => {
    const url = '/schedule?day=2&floor=3#rooms';
    await RouterTestingHarness.create(url);
    const router = TestBed.inject(Router);
    expect(router.url.split('?')[0]).toBe('/login');
    expect(router.parseUrl(router.url).queryParamMap.getAll('returnUrl')).toEqual([url]);
  });

  it('removes malicious and duplicate return targets even on login query changes', async () => {
    const harness = await RouterTestingHarness.create('/login');
    for (const query of ['returnUrl=%2F%2Fevil.invalid', 'returnUrl=%2Fhome&returnUrl=%2Fschedule']) {
      await harness.navigateByUrl('/login?' + query);
      expect(TestBed.inject(Router).url).toBe('/login');
    }
  });

  for (const role of ['EMPLOYEE', 'ADMIN'] as const) {
    it(`shows the correct desktop and mobile invitation links for ${role}`, async () => {
      signIn(role);
      const harness = await RouterTestingHarness.create('/home');
      const root = harness.routeNativeElement!;
      root.querySelector<HTMLButtonElement>('button[aria-controls="mobile-navigation"]')!.click();
      harness.detectChanges();

      for (const menu of ['nav[aria-label="เมนูหลัก"]', '#mobile-navigation']) {
        const nav = root.querySelector(menu)!;
        expect(nav.querySelector('a[href="/schedule"]')).toBeTruthy();
        expect(nav.querySelectorAll('a[href="/admin/users"]').length)
          .toBe(role === 'ADMIN' ? 1 : 0);
      }
    });
  }

  for (const menu of ['account-navigation', 'mobile-navigation']) {
    it(`allows change-password access and one logout through ${menu}`, async () => {
      signIn('EMPLOYEE');
      const harness = await RouterTestingHarness.create('/home');
      const router = TestBed.inject(Router);
      const http = TestBed.inject(HttpTestingController);
      loadAvatar(http);
      vi.spyOn(TestBed.inject(AuthOperationLockService), 'run').mockImplementation(op => op());
      vi.spyOn(TestBed.inject(AuthTabSyncService), 'publish').mockImplementation(() => {});
      const root = harness.routeNativeElement!;
      const toggle = root.querySelector<HTMLButtonElement>(`button[aria-controls="${menu}"]`)!;
      toggle.click();
      harness.detectChanges();
      const nav = root.querySelector('#' + menu)!;
      expect(nav.classList.contains('hidden')).toBe(false);
      nav.querySelector<HTMLAnchorElement>('a[href="/change-password"]')!.click();
      await harness.fixture.whenStable();
      harness.detectChanges();
      expect(router.url).toBe('/change-password');
      expect(nav.classList.contains('hidden')).toBe(true);
      toggle.click();
      harness.detectChanges();
      const button = nav.querySelector('button')!;
      button.click();
      button.click();
      harness.detectChanges();
      expect(button.disabled).toBe(true);
      http.expectOne({method:'POST',url:'/api/auth/logout'}).flush(null);
      await vi.waitFor(() => {
        harness.detectChanges();
        expect(router.url).toBe('/login');
      });
      expect(harness.routeNativeElement?.querySelector('#currentPassword')).toBeNull();
      expect(harness.routeNativeElement?.textContent).toContain('ออกจากระบบแล้ว');
      http.verify();
    });
  }

  it('immediately hides protected content on session loss and stays on login', async () => {
    signIn('ADMIN');
    const harness = await RouterTestingHarness.create('/admin/invitations');
    const root = harness.routeNativeElement!;
    expect(root.querySelector('#invitation-username')).toBeTruthy();
    TestBed.inject(AuthStateService).clearSession();
    harness.detectChanges();
    expect(root.querySelector('#invitation-username')).toBeNull();
    await harness.fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/login');
  });

  it('USR-07 redirects a guest detail route to login without widening returnUrl', async () => {
    await RouterTestingHarness.create('/admin/users/7');
    expect(TestBed.inject(Router).url).toBe('/login');
    TestBed.inject(HttpTestingController).expectNone('/api/admin/users/7');
  });

  it('USR-07 refuses the detail route to an Employee', async () => {
    signIn('EMPLOYEE');
    await RouterTestingHarness.create('/admin/users/7');
    expect(TestBed.inject(Router).url).toBe('/home');
    TestBed.inject(HttpTestingController).expectNone('/api/admin/users/7');
  });

  it('USR-07 allows Admin to open the protected detail route', async () => {
    signIn('ADMIN');
    const harness = await RouterTestingHarness.create('/admin/users/7');
    const http = TestBed.inject(HttpTestingController);
    loadAvatar(http);
    const request = http.expectOne('/api/admin/users/7');
    expect(request.request.method).toBe('GET');
    request.flush({
      profile: {id:7,username:'example.user',firstName:'First',lastName:'Last',email:'test@example.org',
        role:'EMPLOYEE',status:'ACTIVE',createdAt:'2026-12-01T00:00:00Z'},
      locked:false,activatedAt:null,passwordChangedAt:null,statusChangedAt:'2026-12-01T00:00:00Z',security:null,
    });
    harness.detectChanges();
    expect(TestBed.inject(Router).url).toBe('/admin/users/7');
    expect(harness.routeNativeElement?.textContent).toContain('example.user');
    http.verify();
  });


  it('USR-09 rejects guest profile navigation and preserves returnUrl', async () => {
    const harness = await RouterTestingHarness.create('/profile');
    expect(TestBed.inject(Router).url).toBe('/login?returnUrl=%2Fprofile');
    expect(harness.routeNativeElement?.tagName.toLowerCase()).toBe('app-auth-layout');
    const http = TestBed.inject(HttpTestingController);
    http.expectNone('/api/users/me');
    http.verify();
  });

  for (const role of ['EMPLOYEE', 'ADMIN'] as const) {
    it(`USR-09 allows ${role} to open own profile only`, async () => {
      signIn(role);
      const harness = await RouterTestingHarness.create('/profile');
      const http = TestBed.inject(HttpTestingController);
      loadAvatar(http);
      const request = http.expectOne('/api/users/me');
      expect(request.request.method).toBe('GET');
      request.flush({
        id: 1, username: 'usr09.fixture', firstName: 'First', lastName: 'Last',
        email: 'fixture@example.org', role, status: 'ACTIVE',
        createdAt: '2026-12-01T00:00:00Z',
      });
      harness.detectChanges();
      expect(TestBed.inject(Router).url).toBe('/profile');
      expect(harness.routeNativeElement?.tagName.toLowerCase()).toBe('app-main-layout');
      expect(harness.routeNativeElement?.textContent).toContain('usr09.fixture');
      http.expectNone(req => req.url.startsWith('/api/admin/users'));
      http.verify();
    });
  }

  function loadAvatar(http: HttpTestingController) {
    http.expectOne({method:'GET',url:'/api/users/me/avatar'}).flush({initials:'FL',png:null});
  }

  it('synchronizes saved avatars, preserves the previous image on failure and confirms removal', async () => {
    signIn('EMPLOYEE');
    const harness = await RouterTestingHarness.create('/profile');
    const http = TestBed.inject(HttpTestingController);
    loadAvatar(http);
    http.expectOne('/api/users/me').flush({
      id:1, username:'example.user', firstName:'First', lastName:'Last',
      email:'fixture@example.org', role:'EMPLOYEE', status:'ACTIVE', createdAt:'2026-12-01T00:00:00Z',
    });
    harness.detectChanges();
    const root = harness.routeNativeElement!;
    const menu = root.querySelector('button[aria-controls="account-navigation"]')!;
    const page = root.querySelector('app-my-profile')!;
    const click = (label: string) => {
      Array.from(page.querySelectorAll('button')).find(b => b.textContent.trim() === label)!.click();
      harness.detectChanges();
    };
    const url = '/api/users/me/avatar';
    const picker = page.querySelector<HTMLInputElement>('input[type=file]')!;
    const file = new File(['fixture'], 'avatar.png', {type:'image/png'});
    Object.defineProperty(picker, 'files', {value:[file]});
    vi.stubGlobal('URL', class extends URL {
      static override createObjectURL() { return 'blob:preview'; }
      static override revokeObjectURL() {}
    });
    try {
      for (const success of [true,false]) {
        picker.dispatchEvent(new Event('change'));
        harness.detectChanges();
        expect(page.querySelector('img')?.getAttribute('src')).toBe('blob:preview');
        expect(menu.querySelector('img')?.getAttribute('src')).not.toBe('blob:preview');
        click('บันทึกรูป');
        const put = http.expectOne({method:'PUT',url});
        expect(put.request.body).toBe(file);
        expect(put.request.headers.get('Content-Type')).toBe('image/png');
        if (success) put.flush({initials:'FL',png:'YWJj'});
        else put.flush({}, {status:503,statusText:'Unavailable'});
        harness.detectChanges();
        for (const el of [menu,page]) {
          expect(el.querySelector('img')?.getAttribute('src')).toBe('data:image/png;base64,YWJj');
        }
      }
    } finally {
      vi.unstubAllGlobals();
    }
    click('ลบรูป');
    http.expectNone(url);
    click('ยืนยันการลบ');
    http.expectOne({method:'DELETE',url}).flush({initials:'FL',png:null});
    harness.detectChanges();
    for (const el of [menu,page]) {
      expect(el.querySelector('img')).toBeNull();
      expect(el.textContent).toContain('FL');
    }
    http.verify();
  });

  for (const path of ['/admin/buildings', '/admin/buildings/1']) {
    it(`BLD-08 redirects guest from ${path} to login`, async () => {
      await RouterTestingHarness.create(path);
      expect(TestBed.inject(Router).url).toBe('/login');
    });

    it(`BLD-08 blocks EMPLOYEE from ${path}`, async () => {
      signIn('EMPLOYEE');
      await RouterTestingHarness.create(path);
      expect(TestBed.inject(Router).url).not.toBe(path);
    });
  }

  it('BLD-08 allows ADMIN to open /admin/buildings', async () => {
    signIn('ADMIN');
    const harness = await RouterTestingHarness.create('/admin/buildings');
    const http = TestBed.inject(HttpTestingController);
    loadAvatar(http);
    http.expectOne('/api/admin/buildings').flush([]);
    harness.detectChanges();
    expect(TestBed.inject(Router).url).toBe('/admin/buildings');
    expect(harness.routeNativeElement?.textContent).toContain('จัดการอาคารและชั้น');
    http.verify();
  });

  const roomManagementRoutes = [
    '/admin/rooms',
    '/admin/rooms/7',
    '/admin/equipment',
    '/admin/operating-hours',
  ];

  for (const path of roomManagementRoutes) {
    it(`M04 redirects guests from ${path}`, async () => {
      await RouterTestingHarness.create(path);
      expect(TestBed.inject(Router).url).toBe('/login');
      TestBed.inject(HttpTestingController)
        .expectNone(req => req.url.startsWith('/api/admin/'));
    });

    it(`M04 blocks employees from ${path}`, async () => {
      signIn('EMPLOYEE');
      await RouterTestingHarness.create(path);
      expect(TestBed.inject(Router).url).toBe('/home');
      const http = TestBed.inject(HttpTestingController);
      http.expectNone(req => req.url.startsWith('/api/admin/rooms'));
      http.expectNone(req => req.url.startsWith('/api/admin/equipment'));
      http.expectNone(req => req.url.startsWith('/api/admin/operating-hours'));
    });
  }

  it('M04 allows ADMIN access to every room-management route', async () => {
    signIn('ADMIN');
    const harness = await RouterTestingHarness.create('/home');
    const http = TestBed.inject(HttpTestingController);
    loadAvatar(http);

    for (const path of roomManagementRoutes) {
      await harness.navigateByUrl(path);
      expect(TestBed.inject(Router).url).toBe(path);

      if (path === '/admin/rooms') {
        http.expectOne('/api/admin/buildings').flush([]);
        http.expectOne('/api/admin/equipment?page=0&size=100').flush({
          content: [], page: 0, size: 100, totalElements: 0, totalPages: 0,
        });
        http.expectOne('/api/admin/rooms?page=0&size=10').flush({
          content: [], page: 0, size: 10, totalElements: 0, totalPages: 0,
        });
      } else if (path === '/admin/rooms/7') {
        http.expectOne('/api/admin/rooms/7').flush({
          id: 7, buildingId: 2, buildingCode: 'BLD-A', buildingName: 'อาคาร A',
          floorId: 3, floorCode: 'FL-01', floorName: 'ชั้น 1', code: 'MR-07',
          name: 'ห้องประชุม 7', capacity: 8, description: null, displayOrder: 0,
          hasImage: false, status: 'INACTIVE', buildingStatus: 'ACTIVE',
          floorStatus: 'ACTIVE', effectiveStatus: 'INACTIVE',
          unavailableReason: null, createdAt: '2026-12-25T00:00:00Z',
          updatedAt: '2026-12-25T00:00:00Z',
        });
      } else if (path === '/admin/equipment') {
        http.expectOne('/api/admin/equipment?page=0&size=10').flush({
          content: [], page: 0, size: 10, totalElements: 0, totalPages: 0,
        });
      } else {
        http.expectOne('/api/admin/operating-hours').flush([]);
      }
      harness.detectChanges();
    }

    http.verify();
  });
});
