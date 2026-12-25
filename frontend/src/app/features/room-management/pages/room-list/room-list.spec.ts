import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';

import { RoomList } from './room-list';
import { MeetingRoom, RoomPageResponse } from '../../models/room.models';

describe('RoomList', () => {
  let fixture: ComponentFixture<RoomList>;
  let component: RoomList;
  let http: HttpTestingController;

  const room: MeetingRoom = {
    id: 1,
    buildingId: 2,
    buildingCode: 'BLD-A',
    buildingName: 'อาคาร A',
    floorId: 3,
    floorCode: 'FL-01',
    floorName: 'ชั้น 1',
    code: 'MR-01',
    name: 'ห้องประชุม 1',
    capacity: 8,
    description: null,
    displayOrder: 0,
    hasImage: false,
    status: 'ACTIVE',
    buildingStatus: 'ACTIVE',
    floorStatus: 'ACTIVE',
    effectiveStatus: 'ACTIVE',
    unavailableReason: null,
    createdAt: '2026-12-25T00:00:00Z',
    updatedAt: '2026-12-25T00:00:00Z',
  };

  function page(
    content: MeetingRoom[] = [],
    currentPage = 0,
    totalPages = 1,
    totalElements = content.length,
  ): RoomPageResponse {
    return {
      content,
      page: currentPage,
      size: 10,
      totalElements,
      totalPages,
    };
  }

  function loadInitialRequests(): void {
    http.expectOne('/api/admin/buildings').flush([]);
    http.expectOne('/api/admin/equipment?page=0&size=100').flush(page());
    http.expectOne('/api/admin/rooms?page=0&size=10')
      .flush(page([room], 0, 3, 21));
  }

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [RoomList],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    fixture = TestBed.createComponent(RoomList);
    component = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    loadInitialRequests();
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('applies the selected building, floor, status, capacity and equipment filters', () => {
    component.buildingFilter.set(2);
    component.floorFilter.set(3);
    component.statusFilter.set('ACTIVE');
    component.capacityFilter.set(6);
    component.equipmentFilter.set(9);
    component.search.set('  boardroom  ');
    component.load(true);

    const request = http.expectOne(req => req.url === '/api/admin/rooms');
    expect(request.request.params.keys().sort()).toEqual([
      'buildingId', 'equipmentId', 'floorId', 'minCapacity', 'page', 'q',
      'size', 'status',
    ]);
    expect(request.request.params.get('q')).toBe('boardroom');
    expect(request.request.params.get('buildingId')).toBe('2');
    expect(request.request.params.get('floorId')).toBe('3');
    expect(request.request.params.get('status')).toBe('ACTIVE');
    expect(request.request.params.get('minCapacity')).toBe('6');
    expect(request.request.params.get('equipmentId')).toBe('9');
    request.flush(page([room]));
  });

  it('changes pages without changing page size or filters', () => {
    component.search.set('MR');
    component.changePage(1);

    const request = http.expectOne(req =>
      req.url === '/api/admin/rooms' && req.params.get('page') === '1'
    );
    expect(request.request.params.get('size')).toBe('10');
    expect(request.request.params.get('q')).toBe('MR');
    request.flush(page([room], 1, 3, 21));
    expect(component.page()).toBe(1);
  });

  it('rejects invalid capacity and room form values before sending requests', () => {
    component.capacityFilter.set(0);
    component.load();
    expect(component.error()).toContain('จำนวนเต็มตั้งแต่ 1');
    http.expectNone('/api/admin/rooms');

    component.openCreate();
    component.code.set('bad code');
    component.name.set('ห้องทดสอบ');
    component.saveRoom();
    expect(component.formError()).toContain('ตรวจสอบรหัส');
    http.expectNone(req => req.method === 'POST' && req.url === '/api/admin/rooms');

    component.code.set('MR-02');
    component.capacity.set(2);
    component.buildingId.set(2);
    component.floorId.set(3);
    component.saveRoom();
    expect(component.formError()).toContain('เลือกอาคารและชั้น');
    http.expectNone(req => req.method === 'POST' && req.url === '/api/admin/rooms');
  });

  it('creates a room with normalized payload after validating its selected floor', () => {
    component.openCreate();
    component.changeFormBuilding(2);
    http.expectOne('/api/admin/buildings/2/floors').flush([{
      id: 3,
      buildingId: 2,
      code: 'FL-01',
      name: 'ชั้น 1',
      displayOrder: 0,
      status: 'ACTIVE',
      buildingStatus: 'ACTIVE',
      effectiveStatus: 'ACTIVE',
      unavailableReason: null,
      createdAt: room.createdAt,
      updatedAt: room.updatedAt,
    }]);
    component.floorId.set(3);
    component.code.set(' mr-02 ');
    component.name.set(' ห้องใหม่ ');
    component.capacity.set(4);
    component.description.set('   ');
    component.saveRoom();

    const post = http.expectOne({ method: 'POST', url: '/api/admin/rooms' });
    expect(post.request.body).toEqual({
      buildingId: 2,
      floorId: 3,
      code: 'MR-02',
      name: 'ห้องใหม่',
      capacity: 4,
      description: null,
      displayOrder: 0,
    });
    post.flush({ ...room, id: 2, code: 'MR-02', name: 'ห้องใหม่' });

    http.expectOne('/api/admin/rooms?page=0&size=10').flush(page([room]));
    expect(component.success()).toContain('เพิ่มห้องประชุมสำเร็จ');
  });

  it('requires confirmation and a valid reason before changing room status', () => {
    component.openStatusModal(room);
    component.reason.set('สั้น');
    component.confirmed.set(false);
    component.submitStatus();

    expect(component.statusError()).toContain('ยืนยันและระบุเหตุผล');
    http.expectNone(req => req.method === 'PATCH' && req.url.endsWith('/1/status'));

    component.reason.set('ปิดปรับปรุง');
    component.confirmed.set(true);
    component.submitStatus();
    const request = http.expectOne({
      method: 'PATCH',
      url: '/api/admin/rooms/1/status',
    });
    expect(request.request.body).toEqual({
      status: 'INACTIVE',
      reason: 'ปิดปรับปรุง',
      confirmed: true,
    });
    request.flush(null, { status: 409, statusText: 'Conflict' });
    expect(component.statusError()).toContain('เงื่อนไข');
  });

  it('reports affected bookings when room deactivation conflicts', () => {
    component.openStatusModal(room);
    component.reason.set('ปิดปรับปรุง');
    component.confirmed.set(true);
    component.submitStatus();
    http.expectOne('/api/admin/rooms/1/status').flush(
      { errorCode: 'ROOM_HAS_ACTIVE_BOOKINGS', activeBookingCount: 2 },
      { status: 409, statusText: 'Conflict' },
    );
    expect(component.statusError()).toContain('2');
  });

  it('checks the list after an uncertain create response instead of reporting success', () => {
    component.openCreate();
    component.changeFormBuilding(2);
    http.expectOne('/api/admin/buildings/2/floors').flush([{
      id: 3,
      buildingId: 2,
      code: 'FL-01',
      name: 'ชั้น 1',
      displayOrder: 0,
      status: 'ACTIVE',
      buildingStatus: 'ACTIVE',
      effectiveStatus: 'ACTIVE',
      unavailableReason: null,
      createdAt: room.createdAt,
      updatedAt: room.updatedAt,
    }]);
    component.floorId.set(3);
    component.code.set('MR-03');
    component.name.set('ห้องใหม่');
    component.saveRoom();
    http.expectOne({ method: 'POST', url: '/api/admin/rooms' }).flush(
      {},
      { status: 503, statusText: 'Unavailable' },
    );

    expect(component.formOpen()).toBe(false);
    expect(component.error()).toContain('ไม่สามารถยืนยันผลการบันทึก');
    http.expectOne('/api/admin/rooms?page=0&size=10').flush(page([room]));
    expect(component.success()).toBe('');
  });
});
