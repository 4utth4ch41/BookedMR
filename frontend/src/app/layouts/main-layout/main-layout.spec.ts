import { TestBed } from '@angular/core/testing';
import { provideRouter, RouterOutlet } from '@angular/router';
import { By } from '@angular/platform-browser';

import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { AuthStateService } from '../../core/auth/auth-state.service';
import { AuthGenerationService } from '../../core/auth/auth-generation.service';
import { MainLayout } from './main-layout';

describe('MainLayout', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [MainLayout],
      providers: [
        provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
        { provide: AuthGenerationService, useValue: { capture: () => 'test', isCurrent: () => true } },
      ],
    }).compileComponents();
    TestBed.inject(AuthStateService).setSession({
      userId: 1, role: 'EMPLOYEE', accessToken: 'mock-access-token',
      expiresAt: new Date(Date.now() + 900000).toISOString(),
      sessionExpiresAt: new Date(Date.now() + 28800000).toISOString(),
    });
  });

  it('should create the main layout', () => {
    const fixture = TestBed.createComponent(MainLayout);
    expect(fixture.componentInstance).toBeTruthy();
  });

  it('should render BookedMR branding', () => {
    const fixture = TestBed.createComponent(MainLayout);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('header')?.textContent)
      .toContain('BookedMR');
  });

  it('should render the calendar icon', () => {
    const fixture = TestBed.createComponent(MainLayout);
    fixture.detectChanges();

    const icon = fixture.nativeElement.querySelector(
      'svg[lucideCalendarDays]'
    );

    expect(icon).toBeTruthy();
    expect(icon?.querySelector('path, rect, line, circle'))
      .toBeTruthy();
  });

  it('should render the desktop navigation links', () => {
    const fixture = TestBed.createComponent(MainLayout);
    fixture.detectChanges();

    const element = fixture.nativeElement as HTMLElement;

    const links = Array.from(
      element.querySelectorAll('nav[aria-label="เมนูหลัก"] a')
    ).map(link => link.getAttribute('href'));

    expect(links).toEqual([
      '/home',
      '/schedule',
      '/my-bookings',
    ]);
  });

  it('should render the child router outlet', () => {
    const fixture = TestBed.createComponent(MainLayout);
    fixture.detectChanges();

    expect(
      fixture.debugElement.query(By.directive(RouterOutlet))
    ).toBeTruthy();
  });

  it('should keep the mobile menu closed initially', () => {
    const fixture = TestBed.createComponent(MainLayout);
    fixture.detectChanges();

    const element = fixture.nativeElement as HTMLElement;

    expect(fixture.componentInstance.mobileMenuOpen())
      .toBe(false);

    expect(element.querySelector('button')
      ?.getAttribute('aria-expanded')).toBe('false');

    expect(element.querySelector('#mobile-navigation')
      ?.classList.contains('hidden')).toBe(true);
  });

  it('should open the mobile menu when clicking the button', () => {
    const fixture = TestBed.createComponent(MainLayout);
    fixture.detectChanges();

    const element = fixture.nativeElement as HTMLElement;

    element.querySelector('button')!.click();
    fixture.detectChanges();

    expect(fixture.componentInstance.mobileMenuOpen())
      .toBe(true);

    expect(element.querySelector('button')
      ?.getAttribute('aria-expanded')).toBe('true');

    expect(element.querySelector('#mobile-navigation')
      ?.classList.contains('hidden')).toBe(false);
  });

  it('should close the mobile menu when clicking the button again', () => {
    const fixture = TestBed.createComponent(MainLayout);
    fixture.detectChanges();

    const button = fixture.nativeElement.querySelector(
      'button'
    ) as HTMLButtonElement;

    button.click();
    fixture.detectChanges();

    button.click();
    fixture.detectChanges();

    expect(fixture.componentInstance.mobileMenuOpen())
      .toBe(false);
  });

  it('should render the same navigation links and account access on mobile', () => {
    const fixture = TestBed.createComponent(MainLayout);
    fixture.detectChanges();

    const element = fixture.nativeElement as HTMLElement;

    const links = Array.from(
      element.querySelectorAll('#mobile-navigation a')
    ).map(link => link.getAttribute('href'));

    expect(links).toEqual([
      '/home',
      '/schedule',
      '/my-bookings',
      '/profile',
      '/change-password',
    ]);
  });

  it('should close the mobile menu when pressing Escape', () => {
    const fixture = TestBed.createComponent(MainLayout);

    fixture.componentInstance.toggleMobileMenu();
    fixture.detectChanges();

    const header = fixture.nativeElement.querySelector('header');

    header.dispatchEvent(
      new KeyboardEvent('keydown', {
        key: 'Escape',
        bubbles: true,
      })
    );

    fixture.detectChanges();

    expect(fixture.componentInstance.mobileMenuOpen())
      .toBe(false);
  });
});
