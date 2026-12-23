import { ComponentFixture, TestBed } from '@angular/core/testing';
import { AdminInvitations } from './admin-invitations';

describe('AdminInvitations', () => {
  let component: AdminInvitations;
  let fixture: ComponentFixture<AdminInvitations>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [AdminInvitations],
    }).compileComponents();

    fixture = TestBed.createComponent(AdminInvitations);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  function input(id: string, value: string) {
    const element = fixture.nativeElement.querySelector('#' + id) as HTMLInputElement;
    element.value = value;
    element.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();
  }

  function submit(username: string, email = 'invited@example.org') {
    input('firstName', ' First ');
    input('lastName', ' Last ');
    input('invitation-username', username);
    input('invitation-email', email);
    fixture.nativeElement.querySelector('button[type="submit"]').click();
    fixture.detectChanges();
  }

  it.each(['', 'aa', 'a'.repeat(31), ' user', 'user ', 'a b', 'a@b', 'ชื่อ', 'abK'])(
    'blocks preview for invalid username %s',
    username => {
      submit(username);
      const root = fixture.nativeElement as HTMLElement;
      expect(root.querySelector('[role="status"]')).toBeNull();
      expect(root.querySelector('#invitation-username-error')?.textContent).toContain('ชื่อผู้ใช้');
      expect(root.querySelector('#invitation-username')?.getAttribute('aria-invalid')).toBe('true');
    },
  );

  it.each(['Ab_', 'A.1-' + 'Z'.repeat(26)])('previews canonical username %s and resets', username => {
    submit(username);
    const root = fixture.nativeElement as HTMLElement;
    const preview = root.querySelector('[role="status"]')?.textContent;
    expect(preview).toContain(username.toLowerCase());
    expect(preview).toContain('First Last');
    expect(preview).toContain('invited@example.org');
    expect(preview).toContain('EMPLOYEE');
    input('invitation-username', 'updated');
    expect(root.querySelector('[role="status"]')).toBeNull();

    submit(username);
    root.querySelector<HTMLButtonElement>('button[type="button"]')!.click();
    fixture.detectChanges();
    expect(root.querySelector('[role="status"]')).toBeNull();
    for (const id of ['firstName', 'lastName', 'invitation-username', 'invitation-email']) {
      expect(root.querySelector<HTMLInputElement>('#' + id)?.value).toBe('');
    }
    expect(root.querySelector<HTMLSelectElement>('#invitation-role')?.value).toBe('EMPLOYEE');
    expect(root.querySelector('#invitation-username-error')).toBeNull();
  });

  it.each(['', 'invalid'])('still requires a valid email (%s)', email => {
    submit('valid.user', email);
    expect(fixture.nativeElement.querySelector('#invitation-email-error')).toBeTruthy();
    expect(fixture.nativeElement.querySelector('[role="status"]')).toBeNull();
  });
});
