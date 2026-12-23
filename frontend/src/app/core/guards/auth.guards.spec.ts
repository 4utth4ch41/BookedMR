import { TestBed } from '@angular/core/testing';
import {
  ActivatedRouteSnapshot,
  provideRouter,
  Router,
  RouterStateSnapshot,
  UrlTree,
} from '@angular/router';

import { AuthGenerationService } from '../auth/auth-generation.service';
import { AuthStateService } from '../auth/auth-state.service';
import { authGuard, guestGuard } from './auth.guards';

describe('Authentication guards', () => {
  let router: Router;
  let state: AuthStateService;
  const generation = { isCurrent: vi.fn() };

  beforeEach(() => {
    generation.isCurrent.mockReturnValue(true);
    TestBed.configureTestingModule({
      providers: [provideRouter([]), { provide: AuthGenerationService, useValue: generation }],
    });
    router = TestBed.inject(Router);
    state = TestBed.inject(AuthStateService);
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  function guard(url: string) {
    const route = router.routerState.snapshot.root;
    return TestBed.runInInjectionContext(() => authGuard(route, { url } as RouterStateSnapshot));
  }

  function login(url: string) {
    const queryParamMap = router.parseUrl(url).queryParamMap;
    return TestBed.runInInjectionContext(() =>
      guestGuard({ queryParamMap } as ActivatedRouteSnapshot, router.routerState.snapshot),
    );
  }

  it.each([
    'https://evil.invalid/home',
    '//evil.invalid',
    '/\\evil.invalid',
    '/%2fevil.invalid',
    '/%252fevil.invalid',
    'javascript:alert(1)',
    '/home/../login',
    '/schedule%5c%5cevil.invalid',
    '/home?x=%0a',
    '/home?x=%ZZ',
    '/login',
    '/home?returnUrl=https://evil.invalid',
    '/activate?token=fixture',
    '/reset-password?token=fixture',
  ])('drops unsafe or recursive return destination %s in both guards', (target) => {
    for (const result of [guard(target), login('/login?returnUrl=' + encodeURIComponent(target))]) {
      expect(result).toBeInstanceOf(UrlTree);
      expect(router.serializeUrl(result as UrlTree)).toBe('/login');
    }
  });

  it('keeps a guest signed out even when a generation marker is current', () => {
    expect(login('/login')).toBe(true);
    expect(guard('/home')).toBeInstanceOf(UrlTree);
    expect(state.hasSession()).toBe(false);
  });

  it('distinguishes access expiry from absolute session expiry without restoring a session', () => {
    const now = Date.now();
    state.setSession({
      userId: 1,
      role: 'EMPLOYEE',
      accessToken: 'mock-access-token',
      expiresAt: new Date(now + 900_000).toISOString(),
      sessionExpiresAt: new Date(now + 28_800_000).toISOString(),
    });
    const clock = vi.spyOn(Date, 'now').mockReturnValue(now + 900_000);
    expect(state.getValidAccessToken()).toBeNull();
    expect(guard('/schedule')).toBe(true);
    expect(router.serializeUrl(login('/login') as UrlTree)).toBe('/home');

    clock.mockReturnValue(now + 28_800_000);
    expect(router.serializeUrl(guard('/schedule') as UrlTree)).toBe('/login?returnUrl=%2Fschedule');
    expect(login('/login')).toBe(true);
  });
});
