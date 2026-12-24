import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject } from 'rxjs';
import { UserDetail, UserStatus } from '../../models/user.models';
import { UserDetailPage, allowedStatuses } from './user-detail';
import { validManagementText } from '../../../../core/auth/management-text';

const BASE = '/api/admin/users/7';
const AUTH = '/api/auth/admin';
function user(status: UserStatus = 'ACTIVE', role: 'ADMIN' | 'EMPLOYEE' = 'EMPLOYEE', locked: boolean | null = false): UserDetail {
  return {
    profile: {id:7,username:'example.user',firstName:'First',lastName:'Last',email:'old@example.org',
      role,status,createdAt:'2026-12-01T00:00:00Z'},
    locked, activatedAt:status === 'PENDING_ACTIVATION' ? null : '2026-12-01T00:00:00Z',
    passwordChangedAt:null,statusChangedAt:'2026-12-01T00:00:00Z',
    security:{failedAttempts:0,lastSuccessfulLoginAt:null,lastFailedAt:null,lockedAt:null,lastUnlockedAt:null,lastUnlockedBy:null},
  };
}

describe('USR-07 user detail HTTP contract', () => {
  let fixture: ComponentFixture<UserDetailPage>;
  let page: UserDetailPage;
  let http: HttpTestingController;
  let params: BehaviorSubject<ReturnType<typeof convertToParamMap>>;

  beforeEach(async () => {
    params = new BehaviorSubject(convertToParamMap({id:'7'}));
    await TestBed.configureTestingModule({
      imports:[UserDetailPage],
      providers:[provideRouter([]),provideHttpClient(),provideHttpClientTesting(),
        {provide:ActivatedRoute,useValue:{paramMap:params.asObservable()}}],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(UserDetailPage);
    page = fixture.componentInstance;
    fixture.detectChanges();
    // jsdom does not consistently implement the modal methods.
    const dialog = fixture.nativeElement.querySelector('dialog') as HTMLDialogElement;
    dialog.showModal = () => dialog.setAttribute('open','');
    dialog.close = () => dialog.removeAttribute('open');
  });
  afterEach(() => http.verify());

  function initial(detail = user()) {
    const req = http.expectOne(BASE);
    expect(req.request.method).toBe('GET');
    req.flush(detail);
    fixture.detectChanges();
  }
  function finishWrite(detail = user()) {
    http.expectOne(BASE).flush(detail);
    fixture.detectChanges();
  }
  function reasonAndConfirm() {
    page.reason.set('  approved request  ');
    page.confirmed.set(true);
  }

  it('renders the real nested profile response and three tabs', () => {
    initial();
    expect(fixture.nativeElement.textContent).toContain('example.user');
    expect(fixture.nativeElement.querySelectorAll('[role=tab]').length).toBe(3);
  });
  it('cancels old read when navigating to a different ID', () => {
    const old = http.expectOne(BASE);
    params.next(convertToParamMap({id:'8'}));
    expect(old.cancelled).toBe(true);
    const next = {...user(),profile:{...user().profile,id:8}};
    http.expectOne('/api/admin/users/8').flush(next);
    expect(page.detail()?.profile.id).toBe(8);
  });
  it('rejects malformed and unsafe numeric route IDs', () => {
    initial();
    params.next(convertToParamMap({id:'9007199254740993'}));
    expect(page.detail()).toBeNull();
    expect(page.error()).toContain('รหัสผู้ใช้งาน');
    http.expectNone('/api/admin/users/9007199254740993');
  });
  it('shows a safe error on not found', () => {
    http.expectOne(BASE).flush({error:'NOT_FOUND'}, {status:404,statusText:'Not Found'});
    expect(page.detail()).toBeNull();
    expect(page.error()).toContain('ไม่พบผู้ใช้งาน');
  });
  it('sends only trimmed name fields and prevents duplicate writes', () => {
    initial();
    page.openDialog('profile');
    page.firstName.set(' New '); page.lastName.set(' Name ');
    page.submit(); page.submit();
    const req = http.expectOne(BASE+'/profile');
    expect(req.request.method).toBe('PATCH');
    expect(req.request.body).toEqual({firstName:'New',lastName:'Name'});
    req.flush(user());
    finishWrite();
    expect(page.success()).toContain('สำเร็จ');
  });
  it('rejects invalid names without writing', () => {
    initial();
    page.openDialog('profile'); page.firstName.set(' '); page.submit();
    http.expectNone(BASE+'/profile');
    expect(page.dialogError()).not.toBe('');
  });
  it('requires explicit confirmation and a reason for email changes', () => {
    initial();
    page.openDialog('email'); page.email.set('new@example.org'); page.submit();
    http.expectNone(BASE+'/email');
    page.confirmed.set(true); page.reason.set('bad'); page.submit();
    http.expectNone(BASE+'/email');
    reasonAndConfirm(); page.submit();
    const req = http.expectOne(BASE+'/email');
    expect(req.request.method).toBe('PATCH');
    expect(req.request.body).toEqual({email:'new@example.org',reason:'approved request',confirmed:true});
    req.flush(user());
    finishWrite();
  });
  it('rejects the same email irrespective of case', () => {
    initial();
    page.openDialog('email'); page.email.set('OLD@example.org'); reasonAndConfirm(); page.submit();
    http.expectNone(BASE+'/email');
  });
  it('submits only allowed status with exact payload', () => {
    initial();
    page.openDialog('status'); reasonAndConfirm(); page.nextStatus.set('PENDING_ACTIVATION'); page.submit();
    http.expectNone(BASE+'/status');
    page.nextStatus.set('INACTIVE'); page.submit();
    const req = http.expectOne(BASE+'/status');
    expect(req.request.method).toBe('PATCH');
    expect(req.request.body).toEqual({status:'INACTIVE',reason:'approved request',confirmed:true});
    req.flush(user('INACTIVE')); finishWrite(user('INACTIVE'));
  });
  it('promotes only an unlocked active employee', () => {
    initial();
    page.openDialog('promote'); reasonAndConfirm(); page.submit();
    const req = http.expectOne(BASE+'/promote');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({reason:'approved request',confirmed:true});
    req.flush(user('ACTIVE','ADMIN')); finishWrite(user('ACTIVE','ADMIN'));
    expect(page.can('promote')).toBe(false);
  });
  it('protects Admin profile/email/status/promotion', () => {
    initial(user('ACTIVE','ADMIN',true));
    for (const action of ['profile','email','status','promote'] as const) {
      page.openDialog(action); expect(page.action()).toBeNull();
    }
    page.selectTab('security');
    expect(page.can('unlock')).toBe(true);
  });
  it('does not promote locked or unknown-lock accounts', () => {
    initial(user('ACTIVE','EMPLOYEE',null));
    expect(page.can('promote')).toBe(false);
    page.reload(); finishWrite(user('ACTIVE','EMPLOYEE',true));
    expect(page.can('promote')).toBe(false);
  });
  it('unlocks through the auth endpoint with reason and no extra fields', () => {
    initial(user('ACTIVE','ADMIN',true));
    page.openDialog('unlock'); reasonAndConfirm(); page.submit();
    const req = http.expectOne(AUTH+'/users/7/unlock');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({reason:'approved request'});
    req.flush(null,{status:204,statusText:'No Content'}); finishWrite(user('ACTIVE','ADMIN'));
  });
  it('resends pending invitations through the auth endpoint', () => {
    initial(user('PENDING_ACTIVATION','ADMIN',false));
    page.openDialog('resend'); page.confirmed.set(true); page.submit();
    const req = http.expectOne(AUTH+'/invitations/7/resend');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toBeNull();
    req.flush(null,{status:204,statusText:'No Content'}); finishWrite(user('PENDING_ACTIVATION','ADMIN'));
    expect(page.success()).toContain('ยังไม่ยืนยันการรับอีเมล');
  });
  it('handles rate limiting without automatic retry', () => {
    initial(user('PENDING_ACTIVATION'));
    page.openDialog('resend'); page.confirmed.set(true); page.submit();
    http.expectOne(AUTH+'/invitations/7/resend').flush({error:'RATE_LIMITED'}, {status:429,statusText:'Too Many Requests'});
    expect(page.dialogError()).toContain('บ่อยเกินไป');
    http.expectNone(AUTH+'/invitations/7/resend');
  });
  it('blocks a second write after an uncertain response until fresh read', () => {
    initial();
    page.openDialog('email'); page.email.set('new@example.org'); reasonAndConfirm(); page.submit();
    http.expectOne(BASE+'/email').flush({error:'UNAVAILABLE'}, {status:503,statusText:'Service Unavailable'});
    expect(page.needsReload()).toBe(true);
    expect(page.can('email')).toBe(false);
    page.reload(); finishWrite();
    expect(page.can('email')).toBe(true);
  });
  it('ignores a previous account mutation result after route change', () => {
    initial();
    page.openDialog('profile'); page.firstName.set('New'); page.submit();
    const pending = http.expectOne(BASE+'/profile');
    params.next(convertToParamMap({id:'8'}));
    const next = {...user(),profile:{...user().profile,id:8}};
    http.expectOne('/api/admin/users/8').flush(next);
    pending.flush(user());
    expect(page.detail()?.profile.id).toBe(8);
    expect(page.success()).toBe('');
    http.expectNone(BASE);
  });
  it('loads filtered history using actual pagination and eventType parameters', () => {
    initial();
    page.selectTab('history');
    const req = http.expectOne(r => r.url === BASE+'/security-history');
    expect(req.request.method).toBe('GET');
    expect(req.request.params.get('page')).toBe('0');
    expect(req.request.params.get('size')).toBe('10');
    expect(req.request.params.get('eventType')).toBe(page.historyType());
    req.flush({content:[],page:0,size:10,totalElements:0,totalPages:0});
    expect(page.history()?.totalElements).toBe(0);
    page.loadHistory(1);
    const next = http.expectOne(r => r.url === BASE+'/security-history');
    expect(next.request.params.get('page')).toBe('1');
    next.flush({content:[],page:1,size:10,totalElements:0,totalPages:0});
  });
  it('never displays an unrequested login history row', () => {
    initial();
    page.selectTab('history');
    const req = http.expectOne(r => r.url === BASE+'/security-history');
    req.flush({content:[{id:1,eventType:'LOGIN'}],page:0,size:10,totalElements:1,totalPages:1});
    expect(page.history()).toBeNull();
    expect(page.historyError()).not.toBe('');
  });
});

describe('USR-07 rules', () => {
  it('matches all allowed employee status transitions', () => {
    expect(allowedStatuses(user())).toEqual(['SUSPENDED','INACTIVE']);
    expect(allowedStatuses(user('SUSPENDED'))).toEqual(['ACTIVE','INACTIVE']);
    expect(allowedStatuses(user('PENDING_ACTIVATION'))).toEqual(['INACTIVE']);
    const inactive = user('INACTIVE');
    expect(allowedStatuses(inactive)).toEqual(['ACTIVE']);
    expect(allowedStatuses({...inactive,activatedAt:null})).toEqual(['PENDING_ACTIVATION']);
    expect(allowedStatuses(user('ACTIVE','ADMIN'))).toEqual([]);
  });
  it('validates reason by Unicode code points and excludes control characters', () => {
    expect(validManagementText('😀'.repeat(5),5,500)).toBe(true);
    expect(validManagementText('x'.repeat(501),5,500)).toBe(false);
    expect(validManagementText('abcd',5,500)).toBe(false);
    expect(validManagementText('ab\u0000cde',5,500)).toBe(false);
  });
});
