import { AvatarService } from '../../services/avatar.service';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { MyProfile } from './my-profile';
import { UserApiService } from '../../services/user-api.service';
import { UserProfile } from '../../models/user.models';

describe('MyProfile', () => {
  let fixture: ComponentFixture<MyProfile>;
  let component: MyProfile;

  const profile: UserProfile = {
    id: 1,
    username: 'test-user',
    firstName: 'Test',
    lastName: 'User',
    email: 'test@bookedmr.example',
    role: 'EMPLOYEE',
    status: 'ACTIVE',
    createdAt: '2026-12-01T00:00:00Z',
  };

  const api = {
    getMe: vi.fn(),
    updateMe: vi.fn(),
  };

  beforeEach(async () => {
    vi.resetAllMocks();

    api.getMe.mockReturnValue(of({ ...profile }));
    api.updateMe.mockReturnValue(of({ ...profile }));

    await TestBed.configureTestingModule({
      imports: [MyProfile],
      providers: [
        provideRouter([]), AvatarService, provideHttpClient(), provideHttpClientTesting(),
        { provide: UserApiService, useValue: api },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(MyProfile);
    component = fixture.componentInstance;
    TestBed.inject(HttpTestingController).expectOne('/api/users/me/avatar').flush({initials:'TU', png:null});
    fixture.detectChanges();
  });

  it('loads the current user profile', () => {
    expect(api.getMe).toHaveBeenCalledTimes(1);
    expect(component.profile()).toEqual(profile);
    expect(component.loading()).toBe(false);
  });

  it('starts in read-only mode', () => {
    expect(component.editing()).toBe(false);
  });

  it('allows editing personal names', () => {
    component.startEdit();
    expect(component.editing()).toBe(true);
  });

  it('restores original values when editing is cancelled', () => {
    component.startEdit();
    component.firstName.set('Changed');
    component.lastName.set('Changed');

    component.cancel();

    expect(component.firstName()).toBe(profile.firstName);
    expect(component.lastName()).toBe(profile.lastName);
    expect(component.editing()).toBe(false);
    expect(api.updateMe).not.toHaveBeenCalled();
  });

  it('does not save outside editing mode', () => {
    component.save();
    expect(api.updateMe).not.toHaveBeenCalled();
  });

  it('does not send an unchanged profile', () => {
    component.startEdit();
    component.save();

    expect(api.updateMe).not.toHaveBeenCalled();
    expect(component.editing()).toBe(false);
  });

  it('rejects blank names', () => {
    component.startEdit();
    component.firstName.set('   ');
    component.save();

    expect(api.updateMe).not.toHaveBeenCalled();
    expect(component.error()).not.toBe('');
  });

  it('rejects names longer than 100 characters', () => {
    component.startEdit();
    component.lastName.set('a'.repeat(101));
    component.save();

    expect(api.updateMe).not.toHaveBeenCalled();
    expect(component.error()).not.toBe('');
  });

  it('rejects control characters in names', () => {
    component.startEdit();
    component.firstName.set('Test\u0000User');
    component.save();

    expect(api.updateMe).not.toHaveBeenCalled();
    expect(component.error()).not.toBe('');
  });

  it('updates only firstName and lastName', () => {
    const updated = {
      ...profile,
      firstName: 'Updated',
      lastName: 'Name',
    };

    api.updateMe.mockReturnValue(of(updated));

    component.startEdit();
    component.firstName.set('  Updated  ');
    component.lastName.set('  Name  ');
    component.save();

    expect(api.updateMe).toHaveBeenCalledExactlyOnceWith({
      firstName: 'Updated',
      lastName: 'Name',
    });

    expect(component.profile()).toEqual(updated);
    expect(component.editing()).toBe(false);
    expect(component.success()).not.toBe('');
    expect(component.saving()).toBe(false);
  });

  it('supports Thai personal names', () => {
    component.startEdit();
    component.firstName.set('สมชาย');
    component.lastName.set('ใจดี');
    component.save();

    expect(api.updateMe).toHaveBeenCalledWith({
      firstName: 'สมชาย',
      lastName: 'ใจดี',
    });
  });

  it('prevents duplicate save requests', () => {
    const pending = new Subject<UserProfile>();
    api.updateMe.mockReturnValue(pending);

    component.startEdit();
    component.firstName.set('Updated');

    component.save();
    component.save();

    expect(api.updateMe).toHaveBeenCalledTimes(1);
    expect(component.saving()).toBe(true);

    pending.next({ ...profile, firstName: 'Updated' });
    pending.complete();

    expect(component.saving()).toBe(false);
  });

  it('preserves editing state after validation failure', () => {
    api.updateMe.mockReturnValue(
      throwError(() => ({
        status: 400,
        error: { error: 'INVALID_INPUT' },
      })),
    );

    component.startEdit();
    component.firstName.set('Updated');
    component.save();

    expect(component.error()).not.toBe('');
    expect(component.editing()).toBe(true);
    expect(component.saving()).toBe(false);
    expect(component.profile()).toEqual(profile);
  });

  it('requires reload after an uncertain server failure', () => {
    api.updateMe.mockReturnValue(
      throwError(() => ({ status: 500 })),
    );

    component.startEdit();
    component.firstName.set('Updated');
    component.save();

    expect(component.profile()).toBeNull();
    expect(component.editing()).toBe(false);
    expect(component.saving()).toBe(false);
    expect(component.error()).not.toBe('');
  });

  it('allows retry after a profile loading failure', () => {
    api.getMe.mockReturnValueOnce(
      throwError(() => ({ status: 503 })),
    );

    component.load();

    expect(component.profile()).toBeNull();
    expect(component.error()).not.toBe('');

    component.load();

    expect(component.profile()).toEqual(profile);
    expect(component.error()).toBe('');
  });

  it('supports administrator profiles', () => {
    api.getMe.mockReturnValue(
      of({ ...profile, role: 'ADMIN' }),
    );

    component.load();

    expect(component.profile()?.role).toBe('ADMIN');

    component.startEdit();
    expect(component.editing()).toBe(true);
  });

  it('renders only two editable profile fields', () => {
    component.startEdit();
    fixture.detectChanges();

    const inputs = Array.from(
      fixture.nativeElement.querySelectorAll('input'),
    ) as HTMLInputElement[];

    expect(inputs.map(input => input.name)).toEqual([
      'firstName',
      'lastName',
    ]);
  });

  it('provides a link to the existing password change page', () => {
    const link = fixture.nativeElement.querySelector(
      'a[href="/change-password"]',
    );

    expect(link).not.toBeNull();
  });

  it('rejects SVG locally without uploading', () => {
    const input = fixture.nativeElement.querySelector('input[type=file]');
    Object.defineProperty(input, 'files', {value:[new File(['svg'], 'a.svg', {type:'image/svg+xml'})]});
    component.choose(input);
    expect(component.preview()).toBe('');
    expect(component.avatar.error()).toContain('JPEG');
    TestBed.inject(HttpTestingController).verify();
  });
});
