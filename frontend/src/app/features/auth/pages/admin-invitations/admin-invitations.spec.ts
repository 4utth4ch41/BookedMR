import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';

import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';

import { AdminInvitations } from './admin-invitations';

describe('AdminInvitations', () => {
  let fixture: ComponentFixture<AdminInvitations>;
  let http: HttpTestingController;

  const endpoint = '/api/auth/admin/invitations';

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [AdminInvitations],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(AdminInvitations);
    await fixture.whenStable();
  });

  afterEach(() => {
    http.verify();
  });

  function input(id: string, value: string) {
    const element = fixture.nativeElement.querySelector(
      '#' + id
    ) as HTMLInputElement;

    element.value = value;
    element.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();
  }

  function submit(username: string, email = 'invited@example.org') {
    input('firstName', ' First ');
    input('lastName', ' Last ');
    input('invitation-username', username);
    input('invitation-email', email);

    fixture.nativeElement
      .querySelector('button[type="submit"]').click();

    fixture.detectChanges();
  }

  function createUser() {
    submit('Valid.User');
    const request = http.expectOne(endpoint);
    request.flush({ userId: 123 }, {
      status: 201,
      statusText: 'Created',
    });
    fixture.detectChanges();
  }

  function resendButton(): HTMLButtonElement {
    return Array.from(
      (fixture.nativeElement as HTMLElement)
        .querySelectorAll<HTMLButtonElement>('button')
    ).find(button =>
      button.textContent?.includes('ส่งคำเชิญใหม่')
    )!;
  }

  it('should create', () => {
    expect(fixture.componentInstance).toBeTruthy();
  });

  it.each([
    '', 'aa', 'a'.repeat(31), ' user', 'user ',
    'a b', 'a@b', 'ชื่อ', 'abK',
  ])('rejects invalid username %s', username => {
    submit(username);
    http.expectNone(endpoint);

    expect(
      fixture.nativeElement.querySelector(
        '#invitation-username-error'
      )
    ).toBeTruthy();
  });

  it.each(['', 'invalid'])('rejects invalid email %s', email => {
    submit('valid.user', email);
    http.expectNone(endpoint);

    expect(
      fixture.nativeElement.querySelector(
        '#invitation-email-error'
      )
    ).toBeTruthy();
  });

  it.each(['Ab_', 'A.1-' + 'Z'.repeat(26)])(
    'sends canonical username %s',
    username => {
      submit(username);

      const request = http.expectOne(endpoint);

      expect(request.request.method).toBe('POST');
      expect(request.request.withCredentials).toBe(true);

      expect(request.request.body).toEqual({
        firstName: 'First',
        lastName: 'Last',
        username: username.toLowerCase(),
        email: 'invited@example.org',
        role: 'EMPLOYEE',
      });

      request.flush({ userId: 123 }, {
        status: 201,
        statusText: 'Created',
      });

      fixture.detectChanges();

      expect(fixture.nativeElement.textContent)
        .toContain('สร้างบัญชีสำเร็จ');
    },
  );

  it('prevents duplicate submission while loading', () => {
    submit('valid.user');

    const button = fixture.nativeElement.querySelector(
      'button[type="submit"]'
    ) as HTMLButtonElement;

    expect(button.disabled).toBe(true);

    button.click();

    const request = http.expectOne(endpoint);
    request.flush({ userId: 123 });
    fixture.detectChanges();

    expect(button.disabled).toBe(true);
  });

  it('displays conflict error', () => {
    submit('valid.user');

    http.expectOne(endpoint).flush(
      { error: 'CONFLICT' },
      { status: 409, statusText: 'Conflict' },
    );

    fixture.detectChanges();

    expect(
      fixture.nativeElement.querySelector('[role="alert"]')
        ?.textContent
    ).toContain('ข้อมูลขัดแย้งกัน');
  });

  it('warns about uncertain result on service failure', () => {
    submit('valid.user');

    http.expectOne(endpoint).flush(
      { error: 'UNAVAILABLE' },
      { status: 503, statusText: 'Service Unavailable' },
    );

    fixture.detectChanges();

    expect(
      fixture.nativeElement.querySelector('[role="alert"]')
        ?.textContent
    ).toContain('ก่อนดำเนินการซ้ำ');
  });

  it('resends invitation for the created user', () => {
    createUser();

    resendButton().click();
    fixture.detectChanges();

    const request = http.expectOne(
      endpoint + '/123/resend'
    );

    expect(request.request.method).toBe('POST');
    expect(request.request.body).toBeNull();

    request.flush(null, {
      status: 204,
      statusText: 'No Content',
    });

    fixture.detectChanges();

    expect(fixture.nativeElement.textContent)
      .toContain('ดำเนินการส่งคำเชิญใหม่สำเร็จ');
  });

  it('handles resend rate limit', () => {
    createUser();

    resendButton().click();

    http.expectOne(endpoint + '/123/resend').flush(
      { error: 'RATE_LIMITED' },
      { status: 429, statusText: 'Too Many Requests' },
    );

    fixture.detectChanges();

    expect(
      fixture.nativeElement.querySelector('[role="alert"]')
        ?.textContent
    ).toContain('ดำเนินการบ่อยเกินไป');
  });

  it('clears form and result for the next invitation', () => {
    createUser();

    const buttons = Array.from(
      (fixture.nativeElement as HTMLElement)
        .querySelectorAll<HTMLButtonElement>('button')
    );

    buttons.find(button =>
      button.textContent?.includes('เชิญผู้ใช้งานคนถัดไป')
    )!.click();

    fixture.detectChanges();

    expect(fixture.nativeElement.textContent)
      .not.toContain('สร้างบัญชีสำเร็จ');

    for (const id of [
      'firstName', 'lastName',
      'invitation-username', 'invitation-email',
    ]) {
      expect(
        fixture.nativeElement.querySelector('#' + id).value
      ).toBe('');
    }

    expect(
      fixture.nativeElement.querySelector('#invitation-role').value
    ).toBe('EMPLOYEE');
  });

  it('locks invitation fields after account creation', () => {
    createUser();

    for (const id of [
      'firstName',
      'lastName',
      'invitation-username',
      'invitation-email',
      'invitation-role',
    ]) {
      expect(
        fixture.nativeElement.querySelector('#' + id).disabled
      ).toBe(true);
    }
  });

  it('prevents duplicate resend requests', () => {
    createUser();

    resendButton().click();
    fixture.detectChanges();

    expect(resendButton().disabled).toBe(true);

    resendButton().click();

    const request = http.expectOne(
      endpoint + '/123/resend'
    );

    request.flush(null, {
      status: 204,
      statusText: 'No Content',
    });

    fixture.detectChanges();

    expect(resendButton().disabled).toBe(false);
  });

  it('unlocks form after invitation failure', () => {
    submit('valid.user');

    http.expectOne(endpoint).flush(
      { error: 'CONFLICT' },
      { status: 409, statusText: 'Conflict' },
    );

    fixture.detectChanges();

    expect(
      fixture.nativeElement.querySelector(
        '#invitation-username'
      ).disabled
    ).toBe(false);
  });

  function chooseAdmin() {
    const select = fixture.nativeElement.querySelector('#invitation-role') as HTMLSelectElement;
    select.value = 'ADMIN';
    select.dispatchEvent(new Event('change', { bubbles: true }));
    fixture.detectChanges();
  }

  it('requires reason when inviting an Admin', () => {
    chooseAdmin();
    submit('new.admin');
    http.expectNone(endpoint);
    expect(fixture.nativeElement.querySelector('#invitation-reason-error')).toBeTruthy();
  });

  it('rejects an Admin reason under five characters', () => {
    chooseAdmin();
    input('invitation-reason', 'four');
    submit('new.admin');
    http.expectNone(endpoint);
  });

  it('sends a trimmed Admin reason using the actual invitation contract', () => {
    chooseAdmin();
    input('invitation-reason', '  approved by manager  ');
    submit('new.admin');
    const request = http.expectOne(endpoint);
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({
      firstName:'First',lastName:'Last',username:'new.admin',
      email:'invited@example.org',role:'ADMIN',reason:'approved by manager',
    });
    request.flush({userId:123},{status:201,statusText:'Created'});
  });

  it('omits a previously entered reason when the role changes to Employee', () => {
    chooseAdmin();
    input('invitation-reason','approved by manager');
    const select = fixture.nativeElement.querySelector('#invitation-role') as HTMLSelectElement;
    select.value = 'EMPLOYEE';
    select.dispatchEvent(new Event('change',{bubbles:true}));
    fixture.detectChanges();
    submit('new.employee');
    const request = http.expectOne(endpoint);
    expect(request.request.body.role).toBe('EMPLOYEE');
    expect(request.request.body).not.toHaveProperty('reason');
    request.flush({userId:123});
  });

});
