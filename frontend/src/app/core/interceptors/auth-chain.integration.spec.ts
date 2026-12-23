import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { createEnvironmentInjector, EnvironmentInjector } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom, Observable } from 'rxjs';

import { appConfig } from '../../app.config';
import { AuthApiService } from '../auth/auth-api.service';
import { AuthGenerationService } from '../auth/auth-generation.service';
import { AuthOperationLockService } from '../auth/auth-operation-lock.service';
import { AuthStateService } from '../auth/auth-state.service';
import { AuthTabSyncService } from '../auth/auth-tab-sync.service';
import { AuthService } from '../auth/auth.service';
import { CsrfTokenService } from '../auth/csrf-token.service';
import { AuthResponse } from '../auth/models/auth.models';
import { RefreshCoordinatorService } from '../auth/refresh-coordinator.service';

const csrfUrl = '/api/auth/csrf';
const refreshUrl = '/api/auth/refresh';
const protectedUrl = '/api/private';
const markerKey = 'bookedmr.auth.generation';
const sid = '00000000-0000-4000-8000-000000000001';
const otherSid = '00000000-0000-4000-8000-000000000002';
const credentials = { username: 'fixture.user', password: 'synthetic fixture' };

function jwt(sessionId: string | undefined, rotation = 0) {
  const payload = btoa(JSON.stringify({ sid: sessionId, rotation }))
    .replaceAll('+', '-')
    .replaceAll('/', '_')
    .replace(/=+$/, '');
  return `eyJhbGciOiJIUzI1NiJ9.${payload}.c2ln`;
}

function session(overrides: Partial<AuthResponse> = {}): AuthResponse {
  return {
    userId: 1,
    role: 'ADMIN',
    accessToken: jwt(sid),
    expiresAt: new Date(Date.now() + 900_000).toISOString(),
    sessionExpiresAt: new Date(Date.now() + 28_800_000).toISOString(),
    ...overrides,
  };
}

// The test controls acquisition. A second request cannot run until the owner settles.
class ManualLocks {
  private queue: Array<() => void> = [];
  private active = false;
  request = vi.fn((name: string, options: LockOptions, operation: () => Promise<unknown>) => {
    expect(name).toBe('bookedmr-auth-operation');
    expect(options.mode).toBe('exclusive');
    return new Promise((resolve, reject) => {
      this.queue.push(() => {
        this.active = true;
        operation()
          .finally(() => {
            this.active = false;
          })
          .then(resolve, reject);
      });
    });
  });

  grant() {
    expect(this.active).toBe(false);
    const start = this.queue.shift();
    expect(start).toBeDefined();
    start!();
  }

  verify() {
    expect(this.queue).toHaveLength(0);
    expect(this.active).toBe(false);
  }
}

class ManualChannel {
  static channels = new Set<ManualChannel>();
  static messages: Array<() => void> = [];
  onmessage?: (event: MessageEvent) => void;

  constructor(readonly name: string) {
    ManualChannel.channels.add(this);
  }

  postMessage(data: unknown) {
    for (const peer of ManualChannel.channels) {
      if (peer !== this && peer.name === this.name) {
        ManualChannel.messages.push(() => peer.onmessage?.(new MessageEvent('message', { data })));
      }
    }
  }

  static deliver() {
    expect(this.messages.length).toBeGreaterThan(0);
    this.messages.splice(0).forEach((send) => send());
  }

  close() {
    ManualChannel.channels.delete(this);
  }
}

// Separate Angular instances share only the simulated browser coordination primitives and storage.
function createTab() {
  const injector = createEnvironmentInjector(
    [
      ...appConfig.providers,
      provideHttpClientTesting(),
      AuthApiService,
      AuthGenerationService,
      AuthOperationLockService,
      AuthStateService,
      AuthTabSyncService,
      AuthService,
      CsrfTokenService,
      RefreshCoordinatorService,
    ],
    TestBed.inject(EnvironmentInjector),
  );
  return {
    injector,
    client: injector.get(HttpClient),
    http: injector.get(HttpTestingController),
    auth: injector.get(AuthService),
    csrf: injector.get(CsrfTokenService),
    state: injector.get(AuthStateService),
    generation: injector.get(AuthGenerationService),
    refresh: injector.get(RefreshCoordinatorService),
  };
}

type Tab = ReturnType<typeof createTab>;
const drain = () => vi.advanceTimersByTimeAsync(0);

function rejected(source: Observable<unknown>) {
  return firstValueFrom(source).then(
    () => undefined,
    (error: unknown) => error,
  );
}

describe('Authentication HTTP chain', () => {
  const originalLocks = Object.getOwnPropertyDescriptor(navigator, 'locks');
  let locks: ManualLocks;
  let tab: Tab;
  let peer: Tab | undefined;

  beforeEach(() => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2026-01-01T00:00:00Z'));
    locks = new ManualLocks();
    Object.defineProperty(navigator, 'locks', { configurable: true, value: locks });
    vi.stubGlobal('BroadcastChannel', ManualChannel);
    tab = createTab();
  });

  afterEach(async () => {
    await drain();
    try {
      tab.http.verify();
      peer?.http.verify();
      locks.verify();
    } finally {
      tab.injector.destroy();
      peer?.injector.destroy();
      peer = undefined;
      ManualChannel.messages = [];
      localStorage.removeItem(markerKey);
      if (originalLocks) Object.defineProperty(navigator, 'locks', originalLocks);
      else Reflect.deleteProperty(navigator, 'locks');
      vi.restoreAllMocks();
      vi.unstubAllGlobals();
      vi.useRealTimers();
    }
  });

  function start(target = tab, data = session()) {
    const marker = target.generation.begin();
    target.state.setSession(data);
    return marker;
  }

  function startPair() {
    const marker = start();
    peer = createTab();
    // Arrange two already authenticated tabs with the same generation.
    vi.spyOn(crypto, 'randomUUID').mockReturnValueOnce(marker as ReturnType<Crypto['randomUUID']>);
    start(peer);
    expect(tab.generation.isCurrent()).toBe(true);
    return peer;
  }

  function switchAccount() {
    start(tab, session({ userId: 2, accessToken: jwt(otherSid) }));
  }

  async function issueCsrf(target = tab, token = 'fresh') {
    const csrf = target.http.expectOne({ method: 'GET', url: csrfUrl });
    expect(csrf.request.headers.has('Authorization')).toBe(false);
    expect(csrf.request.headers.has('X-XSRF-TOKEN')).toBe(false);
    expect(csrf.request.withCredentials).toBe(true);
    csrf.flush({ token });
    await drain();
  }

  async function beginRefresh(target = tab) {
    locks.grant();
    await issueCsrf(target);
    const refresh = target.http.expectOne({ method: 'POST', url: refreshUrl });
    expect(refresh.request.headers.has('Authorization')).toBe(false);
    expect(refresh.request.headers.get('X-XSRF-TOKEN')).toBe('fresh');
    expect(refresh.request.withCredentials).toBe(true);
    expect(refresh.request.body).toBeNull();
    return refresh;
  }

  it('strips authorization from public health and never adds credentials to external URLs', async () => {
    start();
    const health = firstValueFrom(
      tab.client.get('/api/health?x=1', { headers: { Authorization: 'stale' } }),
    );
    const request = tab.http.expectOne('/api/health?x=1');
    expect(request.request.headers.has('Authorization')).toBe(false);
    request.flush({});
    await health;
    for (const url of [
      'https://external.invalid/api/private',
      '//external.invalid/api/private',
      '/api/../other',
    ]) {
      const result = firstValueFrom(tab.client.post(url, {}));
      const external = tab.http.expectOne(url);
      expect(external.request.headers.has('Authorization')).toBe(false);
      expect(external.request.headers.has('X-XSRF-TOKEN')).toBe(false);
      expect(external.request.withCredentials).toBe(false);
      external.flush({});
      await result;
    }
  });

  it.each(['login', 'refresh', 'activate', 'forgot-password', 'reset-password'])(
    'keeps %s public but attaches fresh CSRF',
    async (endpoint) => {
      start();
      const url = '/api/auth/' + endpoint;
      const done = firstValueFrom(
        tab.client.post(url, {}, { headers: { Authorization: 'stale' } }),
      );
      locks.grant();
      await issueCsrf();
      const req = tab.http.expectOne(url);
      expect(req.request.headers.has('Authorization')).toBe(false);
      expect(req.request.headers.get('X-XSRF-TOKEN')).toBe('fresh');
      req.flush({});
      await done;
    },
  );

  it.each(['GET', 'HEAD', 'OPTIONS', 'TRACE'])(
    'sends only the current Bearer on protected %s',
    async (method) => {
      start();
      const result = firstValueFrom(
        tab.client.request(method, protectedUrl, {
          headers: { Authorization: 'stale', 'X-XSRF-TOKEN': 'stale' },
        }),
      );
      const req = tab.http.expectOne(protectedUrl);
      expect(req.request.headers.getAll('Authorization')).toEqual(['Bearer ' + jwt(sid)]);
      expect(req.request.headers.has('X-XSRF-TOKEN')).toBe(false);
      req.flush(null);
      await result;
    },
  );

  it.each(['missing', 'expired', 'invalidated'])(
    'rejects a %s session before any HTTP',
    async (reason) => {
      if (reason !== 'missing') start();
      if (reason === 'expired') vi.setSystemTime(Date.now() + 28_800_000);
      if (reason === 'invalidated') localStorage.removeItem(markerKey);
      expect(await rejected(tab.client.get(protectedUrl))).toMatchObject({ status: 401 });
      expect(tab.state.hasSession()).toBe(false);
      expect(locks.request).not.toHaveBeenCalled();
    },
  );

  it.each(['POST', 'PUT', 'PATCH', 'DELETE'])(
    'replaces cached and caller supplied CSRF for %s',
    async (method) => {
      start();
      const cached = firstValueFrom(tab.csrf.getToken());
      locks.grant();
      await issueCsrf(tab, 'old');
      await cached;
      const done = firstValueFrom(
        tab.client.request(method, protectedUrl, { headers: { 'X-XSRF-TOKEN': 'old' } }),
      );
      locks.grant();
      tab.http.expectNone(protectedUrl);
      await issueCsrf();
      const req = tab.http.expectOne(protectedUrl);
      expect(req.request.headers.getAll('X-XSRF-TOKEN')).toEqual(['fresh']);
      expect(req.request.headers.get('Authorization')).toBe('Bearer ' + jwt(sid));
      expect(req.request.withCredentials).toBe(true);
      req.flush({});
      await done;
    },
  );

  it.each(['http', 'blank', 'cleared'])(
    'blocks unsafe dispatch on %s CSRF failure',
    async (failure) => {
      start();
      const error = rejected(tab.client.post(protectedUrl, {}));
      locks.grant();
      const req = tab.http.expectOne(csrfUrl);
      if (failure === 'cleared') tab.csrf.clearToken();
      if (failure === 'http') req.flush({}, { status: 403, statusText: 'Forbidden' });
      else req.flush({ token: failure === 'blank' ? ' ' : 'stale' });
      if (failure === 'http') expect(await error).toMatchObject({ status: 403 });
      else expect(await error).toBeInstanceOf(Error);
      tab.http.expectNone(protectedUrl);
    },
  );

  it('keeps a replacement CSRF flight when the stale request finishes', async () => {
    const old = rejected(tab.csrf.getToken());
    locks.grant();
    tab.csrf.clearToken();
    const fresh = firstValueFrom(tab.csrf.getToken());
    await issueCsrf(tab, 'obsolete');
    expect(await old).toBeInstanceOf(Error);
    const follower = firstValueFrom(tab.csrf.getToken());
    locks.grant();
    await issueCsrf();
    expect(await Promise.all([fresh, follower])).toEqual(['fresh', 'fresh']);
    expect(locks.request).toHaveBeenCalledTimes(2);
  });

  it('shares one refresh after access expiry and releases the lock before an unsafe request', async () => {
    const original = session();
    start(tab, original);
    vi.setSystemTime(Date.now() + 900_000);
    const first = firstValueFrom(tab.client.get(protectedUrl));
    const second = firstValueFrom(tab.client.post(protectedUrl, {}));
    expect(locks.request).toHaveBeenCalledTimes(1);
    const refresh = await beginRefresh();
    const renewed = session({
      accessToken: jwt(sid, 1),
      sessionExpiresAt: original.sessionExpiresAt,
    });
    refresh.flush(renewed);
    await drain();
    const read = tab.http.expectOne({ method: 'GET', url: protectedUrl });
    expect(read.request.headers.get('Authorization')).toBe('Bearer ' + renewed.accessToken);
    read.flush({});
    locks.grant();
    await issueCsrf(tab, 'after-rotation');
    const write = tab.http.expectOne({ method: 'POST', url: protectedUrl });
    expect(write.request.headers.get('Authorization')).toBe('Bearer ' + renewed.accessToken);
    expect(write.request.headers.get('X-XSRF-TOKEN')).toBe('after-rotation');
    write.flush({});
    await Promise.all([first, second]);
    expect(locks.request).toHaveBeenCalledTimes(2);
  });

  it('serializes refresh across two tabs including CSRF and the complete rotation', async () => {
    const other = startPair();
    const first = firstValueFrom(tab.refresh.refresh());
    const second = firstValueFrom(other.refresh.refresh());
    expect(locks.request).toHaveBeenCalledTimes(2);
    const one = await beginRefresh();
    other.http.expectNone(() => true);
    one.flush(session({ accessToken: jwt(sid, 1) }));
    expect(await first).toBe(jwt(sid, 1));
    const two = await beginRefresh(other);
    two.flush(session({ accessToken: jwt(sid, 2) }));
    expect(await second).toBe(jwt(sid, 2));
  });

  it.each(['userId', 'expiry', 'sid', 'absent sid', 'malformed JWT'])(
    'rejects refresh with inconsistent %s',
    async (reason) => {
      start(tab, session({ expiresAt: new Date(Date.now() + 10_000).toISOString() }));
      const error = rejected(tab.client.get(protectedUrl));
      const req = await beginRefresh();
      const response = session({ accessToken: jwt(sid, 1) });
      if (reason === 'userId') response.userId++;
      if (reason === 'expiry')
        response.sessionExpiresAt = new Date(Date.now() + 29_000_000).toISOString();
      if (reason === 'sid') response.accessToken = jwt(otherSid);
      if (reason === 'absent sid') response.accessToken = jwt(undefined);
      if (reason === 'malformed JWT') response.accessToken = 'bad.!.jwt';
      req.flush(response);
      await drain();
      tab.http.expectNone(protectedUrl);
      expect(await error).toBeInstanceOf(Error);
      expect(tab.state.hasSession()).toBe(false);
      expect(tab.generation.isCurrent()).toBe(false);
    },
  );

  it.each(['unauthorized', 'network'])(
    'never retries an uncertain rotation on %s failure, even in the waiting tab',
    async (reason) => {
      const other = startPair();
      const failed = rejected(tab.refresh.refresh());
      const waiting = rejected(other.refresh.refresh());
      const req = await beginRefresh();
      if (reason === 'network') req.error(new ProgressEvent('error'));
      else req.flush({}, { status: 401, statusText: 'Unauthorized' });
      expect(await failed).toBeInstanceOf(HttpErrorResponse);
      expect(tab.state.hasSession()).toBe(false);
      ManualChannel.deliver();
      expect(other.state.hasSession()).toBe(false);
      locks.grant();
      expect(await waiting).toBeInstanceOf(Error);
      expect(await rejected(tab.client.get(protectedUrl))).toMatchObject({ status: 401 });
      expect(locks.request).toHaveBeenCalledTimes(2);
    },
  );

  it.each(['missing', 'rejected'])('fails closed when Web Locks are %s', async (reason) => {
    start(tab, session({ expiresAt: new Date(Date.now() + 1_000).toISOString() }));
    if (reason === 'missing') Reflect.deleteProperty(navigator, 'locks');
    else locks.request.mockRejectedValueOnce(new Error('Lock refused'));
    expect(await rejected(tab.client.get(protectedUrl))).toBeInstanceOf(Error);
    expect(tab.state.hasSession()).toBe(false);
    expect(tab.generation.capture()).toBeNull();
  });

  it.each([401, 403])('does not replay an unsafe request on HTTP %i', async (status) => {
    start();
    const error = rejected(tab.client.post(protectedUrl, {}));
    locks.grant();
    await issueCsrf();
    tab.http.expectOne(protectedUrl).flush({}, { status, statusText: 'Denied' });
    expect(await error).toMatchObject({ status });
    expect(locks.request).toHaveBeenCalledTimes(1);
  });

  it.each(['queue', 'csrf', 'response'])(
    'rejects a protected write if generation changes during %s',
    async (stage) => {
      start();
      const error = rejected(tab.client.post(protectedUrl, {}));
      if (stage === 'queue') switchAccount();
      locks.grant();
      if (stage === 'csrf') switchAccount();
      if (stage !== 'queue') await issueCsrf();
      if (stage === 'response') {
        switchAccount();
        tab.http.expectOne(protectedUrl).flush({});
      }
      expect(await error).toMatchObject({ status: 401 });
      expect(tab.state.getValidAccessToken()).toBe(jwt(otherSid));
    },
  );

  it('never sends a Bearer superseded while waiting for CSRF', async () => {
    start();
    const error = rejected(tab.client.post(protectedUrl, {}));
    locks.grant();
    tab.state.setSession(session({ accessToken: jwt(sid, 1) }));
    await issueCsrf();
    tab.http.expectNone(protectedUrl);
    expect(await error).toMatchObject({ status: 401 });
    expect(tab.state.getValidAccessToken()).toBe(jwt(sid, 1));
  });

  it('discards a late protected read from an invalidated generation before delivery', async () => {
    start();
    const error = rejected(tab.client.get(protectedUrl));
    localStorage.removeItem(markerKey);
    tab.http.expectOne(protectedUrl).flush({ previous: true });
    expect(await error).toMatchObject({ status: 401 });
  });

  it.each(['queue', 'csrf', 'response', 'failure'])(
    'isolates an old refresh during %s from the new session',
    async (stage) => {
      start();
      const error = rejected(tab.refresh.refresh());
      if (stage === 'queue') switchAccount();
      locks.grant();
      if (stage === 'csrf') switchAccount();
      if (stage !== 'queue') await issueCsrf();
      if (stage === 'response' || stage === 'failure') {
        const req = tab.http.expectOne(refreshUrl);
        switchAccount();
        if (stage === 'failure') req.flush({}, { status: 401, statusText: 'Denied' });
        else req.flush(session({ accessToken: jwt(sid, 1) }));
      }
      await drain();
      tab.http.expectNone(() => true);
      if (stage === 'failure') expect(await error).toMatchObject({ status: 401 });
      else expect(await error).toBeInstanceOf(Error);
      expect(tab.state.getValidAccessToken()).toBe(jwt(otherSid));
      expect(tab.generation.isCurrent()).toBe(true);
    },
  );

  it('does not join a pending refresh from a cleared account', async () => {
    start();
    const old = rejected(tab.refresh.refresh());
    const req = await beginRefresh();
    tab.auth.clearLocalAuthentication();
    switchAccount();
    const fresh = firstValueFrom(tab.refresh.refresh());
    expect(locks.request).toHaveBeenCalledTimes(2);
    req.flush(session());
    expect(await old).toBeInstanceOf(Error);
    const next = await beginRefresh();
    next.flush(session({ userId: 2, accessToken: jwt(otherSid, 1) }));
    expect(await fresh).toBe(jwt(otherSid, 1));
  });

  it('rejects a queued login after another tab changes account', async () => {
    const other = startPair();
    const error = rejected(tab.auth.login(credentials));
    start(other);
    locks.grant();
    await drain();
    tab.http.expectNone(() => true);
    expect(await error).toBeInstanceOf(Error);
    expect(other.generation.isCurrent()).toBe(true);
  });

  it('does not clear a newer session on late login completion', async () => {
    const error = rejected(tab.auth.login(credentials));
    locks.grant();
    await issueCsrf();
    switchAccount();
    tab.http.expectOne('/api/auth/login').flush(session());
    expect(await error).toBeInstanceOf(Error);
    expect(tab.state.getValidAccessToken()).toBe(jwt(otherSid));
    expect(tab.generation.isCurrent()).toBe(true);
  });

  it('uses one lock for login, invalidates peers and persists only a generation marker', async () => {
    const other = startPair();
    const writes = vi.spyOn(Storage.prototype, 'setItem');
    const done = firstValueFrom(tab.auth.login(credentials));
    locks.grant();
    ManualChannel.deliver();
    expect(other.state.hasSession()).toBe(false);
    await issueCsrf();
    const login = tab.http.expectOne('/api/auth/login');
    expect(login.request.body).toEqual(credentials);
    expect(login.request.headers.has('Authorization')).toBe(false);
    expect(login.request.headers.get('X-XSRF-TOKEN')).toBe('fresh');
    login.flush(session());
    await done;
    expect(locks.request).toHaveBeenCalledTimes(1);
    const renewed = firstValueFrom(tab.refresh.refresh());
    (await beginRefresh()).flush(session({ accessToken: jwt(sid, 1) }));
    expect(await renewed).toBe(jwt(sid, 1));
    expect(writes.mock.calls).toEqual([[markerKey, tab.generation.capture()]]);
    expect(localStorage.getItem(markerKey)).toBe(tab.generation.capture());
    expect(sessionStorage.length).toBe(0);
  });

  it('does not wait on a CSRF flight queued behind the current refresh lock', async () => {
    start();
    const failed = rejected(tab.refresh.refresh());
    locks.grant();
    tab.http.expectOne(csrfUrl).flush({ token: 'superseded' });
    // Replace the preflight before the refresh continuation dispatches its POST.
    tab.csrf.clearToken();
    const queued = rejected(tab.csrf.getToken());
    await drain();
    tab.http.expectNone(refreshUrl);
    locks.grant();
    await issueCsrf();
    expect(await failed).toBeInstanceOf(Error);
    expect(await queued).toBeInstanceOf(Error);
    expect(tab.state.hasSession()).toBe(false);
  });

  it('discards a queued public refresh if another account took over the cookie', async () => {
    const other = startPair();
    const failed = rejected(tab.client.post(refreshUrl, null));
    start(other);
    locks.grant();
    await drain();
    tab.http.expectNone(() => true);
    expect(await failed).toMatchObject({ status: 401 });
    expect(other.generation.isCurrent()).toBe(true);
  });

  it('ignores a delayed invalidation that predates the current account', async () => {
    const other = startPair();
    const failed = rejected(other.refresh.refresh());
    (await beginRefresh(other)).flush({}, { status: 401, statusText: 'Denied' });
    expect(await failed).toMatchObject({ status: 401 });
    switchAccount();
    ManualChannel.deliver();
    expect(tab.state.getValidAccessToken()).toBe(jwt(otherSid));
    expect(tab.generation.isCurrent()).toBe(true);
  });

  it('rejects a refresh without a trustworthy prior sid before sending the cookie', async () => {
    start(tab, session({ accessToken: jwt(undefined) }));
    const failed = rejected(tab.refresh.refresh());
    locks.grant();
    await drain();
    tab.http.expectNone(() => true);
    expect(await failed).toBeInstanceOf(Error);
    expect(tab.state.hasSession()).toBe(false);
  });

  it('rejects refresh before rotation if shared generation changes without a broadcast', async () => {
    const other = startPair();
    const failed = rejected(tab.refresh.refresh());
    locks.grant();
    start(other);
    await issueCsrf();
    tab.http.expectNone(refreshUrl);
    expect(await failed).toBeInstanceOf(Error);
    expect(other.generation.isCurrent()).toBe(true);
  });

  it('blocks unsafe dispatch when the access token expires during CSRF', async () => {
    start();
    const failed = rejected(tab.client.post(protectedUrl, {}));
    locks.grant();
    vi.setSystemTime(Date.now() + 900_000);
    await issueCsrf();
    tab.http.expectNone(protectedUrl);
    expect(await failed).toMatchObject({ status: 401 });
  });

  it('discards error bodies belonging to a previous account', async () => {
    start();
    const failed = rejected(tab.client.get(protectedUrl));
    switchAccount();
    tab.http
      .expectOne(protectedUrl)
      .flush({ previous: true }, { status: 403, statusText: 'Denied' });
    expect(await failed).toMatchObject({ status: 401, error: { error: 'UNAUTHORIZED' } });
    expect(tab.state.getValidAccessToken()).toBe(jwt(otherSid));
  });
});
