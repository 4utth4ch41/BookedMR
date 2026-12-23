import { TestBed } from '@angular/core/testing';
import { provideRouter, RouterOutlet } from '@angular/router';
import { By } from '@angular/platform-browser';

import { AuthLayout } from './auth-layout';

describe('AuthLayout', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [AuthLayout],
      providers: [provideRouter([])],
    }).compileComponents();
  });

  it('should create the authentication layout', () => {
    const fixture = TestBed.createComponent(AuthLayout);

    expect(fixture.componentInstance).toBeTruthy();
  });

  it('should render BookedMR branding', () => {
    const fixture = TestBed.createComponent(AuthLayout);
    fixture.detectChanges();

    const element = fixture.nativeElement as HTMLElement;

    expect(element.querySelector('header')?.textContent)
      .toContain('BookedMR');
  });

  it('should render the calendar icon', () => {
    const fixture = TestBed.createComponent(AuthLayout);
    fixture.detectChanges();

    const element = fixture.nativeElement as HTMLElement;
    const icon = element.querySelector(
      'svg[lucideCalendarDays]'
    );

    expect(icon).toBeTruthy();
    expect(icon?.querySelector('path, rect, line, circle'))
      .toBeTruthy();
  });

  it('should render the child router outlet', () => {
    const fixture = TestBed.createComponent(AuthLayout);
    fixture.detectChanges();

    expect(
      fixture.debugElement.query(By.directive(RouterOutlet))
    ).toBeTruthy();
  });
});
