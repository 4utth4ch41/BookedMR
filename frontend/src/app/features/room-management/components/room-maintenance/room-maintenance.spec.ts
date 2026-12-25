import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';

import { RoomMaintenancePanel } from './room-maintenance';
import { Maintenance, MaintenancePageResponse } from '../../models/maintenance.models';

describe('RoomMaintenancePanel', () => {
  let fixture: ComponentFixture<RoomMaintenancePanel>;
  let component: RoomMaintenancePanel;
  let http: HttpTestingController;

  const scheduled: Maintenance = {
    id: 10,
    roomId: 7,
    startAt: '2030-01-02T02:30:00.000Z',
    endAt: '2030-01-02T04:00:00.000Z',
    reason: 'ปรับปรุงระบบไฟฟ้า',
    status: 'SCHEDULED',
    createdBy: 1,
    createdAt: '2029-12-01T00:00:00Z',
    revokedBy: null,
    revokedAt: null,
  };

  function page(
    items: Maintenance[] = [],
    currentPage = 0,
    totalPages = 1,
  ): MaintenancePageResponse {
    return {
      content: items,
      page: currentPage,
      size: 10,
      totalElements: items.length,
      totalPages,
    };
  }

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [RoomMaintenancePanel],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    fixture = TestBed.createComponent(RoomMaintenancePanel);
    fixture.componentRef.setInput('roomId', 7);
    component = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne('/api/admin/rooms/7/maintenance?page=0&size=10')
      .flush({ ...page([scheduled]), totalElements: 21, totalPages: 3 });
  });

  afterEach(() => http.verify());

  it('converts Bangkok local time to UTC instants for create and scheduled updates', () => {
    component.openForm();
    component.startDate.set('2030-01-02');
    component.startTime.set('09:30');
    component.endDate.set('2030-01-02');
    component.endTime.set('11:00');
    component.reason.set('ปรับปรุงระบบไฟฟ้า');
    component.save();

    const request = http.expectOne({
      method: 'POST',
      url: '/api/admin/rooms/7/maintenance',
    });
    expect(request.request.body).toEqual({
      startAt: '2030-01-02T02:30:00.000Z',
      endAt: '2030-01-02T04:00:00.000Z',
      reason: 'ปรับปรุงระบบไฟฟ้า',
    });
    request.flush(scheduled);
    http.expectOne('/api/admin/rooms/7/maintenance?page=0&size=10').flush(page([scheduled]));

    component.openForm(scheduled);
    expect(component.startDate()).toBe('2030-01-02');
    expect(component.startTime()).toBe('09:30');
    expect(component.endTime()).toBe('11:00');
    component.reason.set('ปรับปรุงระบบไฟฟ้าใหม่');
    component.save();
    const update = http.expectOne({
      method: 'PATCH',
      url: '/api/admin/rooms/7/maintenance/10',
    });
    expect(update.request.body.startAt).toBe('2030-01-02T02:30:00.000Z');
    update.flush(scheduled);
    http.expectOne('/api/admin/rooms/7/maintenance?page=0&size=10').flush(page([scheduled]));
  });

  it('rejects invalid or non-increasing maintenance periods', () => {
    component.openForm();
    component.startDate.set('2030-02-30');
    component.startTime.set('09:30');
    component.endDate.set('2030-03-01');
    component.endTime.set('11:00');
    component.reason.set('ปรับปรุงระบบไฟฟ้า');
    component.save();
    expect(component.formError()).toContain('ช่วงเวลาในอนาคต');
    http.expectNone(req => req.method === 'POST');

    component.startDate.set('2030-03-01');
    component.endDate.set('2030-03-01');
    component.endTime.set('09:30');
    component.save();
    expect(component.formError()).toContain('ช่วงเวลาในอนาคต');
    http.expectNone(req => req.method === 'POST');
  });

  it('reports maintenance overlap and booking conflicts without treating them as success', () => {
    component.openForm();
    component.startDate.set('2030-01-02');
    component.startTime.set('09:30');
    component.endDate.set('2030-01-02');
    component.endTime.set('11:00');
    component.reason.set('ปรับปรุงระบบไฟฟ้า');
    component.save();
    http.expectOne('/api/admin/rooms/7/maintenance').flush(
      { errorCode: 'MAINTENANCE_OVERLAP' },
      { status: 409, statusText: 'Conflict' },
    );
    expect(component.formError()).toContain('ซ้ำซ้อน');

    component.save();
    http.expectOne('/api/admin/rooms/7/maintenance').flush(
      { activeBookingCount: 2 },
      { status: 409, statusText: 'Conflict' },
    );
    expect(component.formError()).toContain('2');
  });

  it('restricts edits and revocations by lifecycle state and requires confirmation', () => {
    const completed: Maintenance = { ...scheduled, status: 'COMPLETED' };
    component.openForm(completed);
    expect(component.formOpen()).toBe(false);
    component.openRevoke(completed);
    expect(component.revokeTarget()).toBeNull();
    http.expectNone(req => req.method === 'PATCH' || req.url.endsWith('/revoke'));

    component.openRevoke(scheduled);
    component.revokeReason.set('สั้น');
    component.revoke();
    expect(component.formError()).toContain('ยืนยันและระบุเหตุผล');
    http.expectNone(req => req.url.endsWith('/revoke'));

    component.revokeReason.set('เปลี่ยนแผนการบำรุงรักษา');
    component.confirmed.set(true);
    component.revoke();
    const request = http.expectOne({
      method: 'POST',
      url: '/api/admin/rooms/7/maintenance/10/revoke',
    });
    expect(request.request.body).toEqual({
      reason: 'เปลี่ยนแผนการบำรุงรักษา',
      confirmed: true,
    });
    request.flush({ ...scheduled, status: 'REVOKED' });
    http.expectOne('/api/admin/rooms/7/maintenance?page=0&size=10').flush(page());
  });

  it('does not let a pagination change retrigger the room-id effect', () => {
    component.changePage(1);

    const requests = http.match(req =>
      req.url === '/api/admin/rooms/7/maintenance'
    );
    expect(requests).toHaveLength(1);
    expect(requests[0].request.params.get('page')).toBe('1');
    expect(requests[0].request.params.get('size')).toBe('10');
    requests[0].flush(page([scheduled], 1, 3));
    expect(component.page()).toBe(1);
  });
});
