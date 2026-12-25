import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';

import { OperatingHoursPanel } from './operating-hours-panel';
import {
  OperatingHours,
  WEEKDAYS,
} from '../../models/operating-hours.models';

describe('OperatingHoursPanel', () => {
  let fixture: ComponentFixture<OperatingHoursPanel>;
  let component: OperatingHoursPanel;
  let http: HttpTestingController;

  const week: OperatingHours[] = WEEKDAYS.map(day => ({
    dayOfWeek: day.value,
    openTime: '08:30:00',
    closeTime: '17:30:00',
    closed: false,
    source: 'GLOBAL',
  }));

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [OperatingHoursPanel],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(OperatingHoursPanel);
    component = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);

    fixture.detectChanges();
    http.expectOne('/api/admin/operating-hours').flush(week);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('loads all seven weekdays', () => {
    expect(component.rows().length).toBe(7);
  });

  it('provides exactly 48 half-hour slots', () => {
    expect(component.slots.length).toBe(48);
    expect(component.slots[0]).toBe('00:00');
    expect(component.slots[47]).toBe('23:30');
  });

  it('rejects invalid time ranges', () => {
    component.edit(1);
    component.closed.set(false);
    component.openTime.set('17:30');
    component.closeTime.set('08:30');

    component.save();

    http.expectNone('/api/admin/operating-hours/1');
    expect(component.error()).not.toBe('');
  });

  it('rejects times outside half-hour slots', () => {
    component.edit(1);
    component.closed.set(false);
    component.openTime.set('08:15');
    component.closeTime.set('17:30');

    component.save();

    http.expectNone('/api/admin/operating-hours/1');
    expect(component.error()).not.toBe('');
  });

  it('preserves local operating hours without timezone conversion', () => {
    component.edit(1);
    component.closed.set(false);
    component.openTime.set('09:00');
    component.closeTime.set('18:30');

    component.save();

    const request = http.expectOne({
      method: 'PUT',
      url: '/api/admin/operating-hours/1',
    });

    expect(request.request.body).toEqual({
      closed: false,
      openTime: '09:00:00',
      closeTime: '18:30:00',
    });

    request.flush({
      ...week[0],
      openTime: '09:00:00',
      closeTime: '18:30:00',
    });

    http.expectOne('/api/admin/operating-hours').flush(week);
    expect(component.saving()).toBe(false);
  });

  it('sends null times when explicitly closed', () => {
    component.edit(1);
    component.closed.set(true);
    component.save();

    const request = http.expectOne({
      method: 'PUT',
      url: '/api/admin/operating-hours/1',
    });

    expect(request.request.body).toEqual({
      closed: true,
      openTime: null,
      closeTime: null,
    });

    request.flush({
      ...week[0],
      closed: true,
      openTime: null,
      closeTime: null,
    });

    http.expectOne('/api/admin/operating-hours').flush(week);
  });

  it('displays affected booking count on conflict', () => {
    component.edit(1);
    component.closed.set(true);
    component.save();

    http.expectOne({
      method: 'PUT',
      url: '/api/admin/operating-hours/1',
    }).flush(
      {
        errorCode: 'OPERATING_HOURS_BOOKING_CONFLICT',
        activeBookingCount: 3,
      },
      {
        status: 409,
        statusText: 'Conflict',
      },
    );

    expect(component.error()).toContain('3');
    expect(component.saving()).toBe(false);
  });
});
