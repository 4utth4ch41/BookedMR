import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';

import { RoomEquipmentPanel } from './room-equipment';
import { Equipment, EquipmentPageResponse, RoomEquipment } from '../../models/equipment.models';

describe('RoomEquipmentPanel', () => {
  let fixture: ComponentFixture<RoomEquipmentPanel>;
  let component: RoomEquipmentPanel;
  let http: HttpTestingController;

  const activeOption: Equipment = {
    id: 4,
    code: 'DISPLAY',
    name: 'จอแสดงผล',
    description: null,
    status: 'ACTIVE',
    assignedRoomCount: 1,
    createdAt: '2026-12-25T00:00:00Z',
    updatedAt: '2026-12-25T00:00:00Z',
  };
  const activeAssignment: RoomEquipment = {
    roomId: 1,
    equipmentId: 4,
    code: 'DISPLAY',
    name: 'จอแสดงผล',
    quantity: 2,
    status: 'ACTIVE',
    createdAt: '2026-12-25T00:00:00Z',
    updatedAt: '2026-12-25T00:00:00Z',
  };
  const inactiveAssignment: RoomEquipment = {
    ...activeAssignment,
    equipmentId: 5,
    code: 'OLD',
    name: 'อุปกรณ์เก่า',
    status: 'INACTIVE',
  };

  function equipmentPage(items: Equipment[] = []): EquipmentPageResponse {
    return {
      content: items,
      page: 0,
      size: 100,
      totalElements: items.length,
      totalPages: 1,
    };
  }

  function loadPanel(items: RoomEquipment[], options: Equipment[] = [activeOption]): void {
    http.expectOne('/api/admin/rooms/1/equipment').flush(items);
    http.expectOne('/api/admin/equipment?page=0&size=100&status=ACTIVE')
      .flush(equipmentPage(options));
    fixture.detectChanges();
  }

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [RoomEquipmentPanel],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    fixture = TestBed.createComponent(RoomEquipmentPanel);
    fixture.componentRef.setInput('roomId', 1);
    component = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    loadPanel([], [activeOption]);
  });

  afterEach(() => http.verify());

  it('validates positive integer quantity before assigning equipment', () => {
    component.selected.set(activeOption.id);
    component.quantity.set(0);
    component.save();
    expect(component.error()).toContain('จำนวนเต็มตั้งแต่ 1');
    http.expectNone(req => req.method === 'PUT' && req.url.includes('/equipment/4'));

    component.quantity.set(1.5);
    component.save();
    expect(component.error()).toContain('จำนวนเต็มตั้งแต่ 1');
    http.expectNone(req => req.method === 'PUT' && req.url.includes('/equipment/4'));
  });

  it('assigns a valid quantity and reloads room assignments', () => {
    component.selected.set(activeOption.id);
    component.quantity.set(3);
    component.save();
    const request = http.expectOne({
      method: 'PUT',
      url: '/api/admin/rooms/1/equipment/4',
    });
    expect(request.request.body).toEqual({ quantity: 3 });
    request.flush({ ...activeAssignment, quantity: 3 });

    loadPanel([{ ...activeAssignment, quantity: 3 }]);
    expect(component.items()[0].quantity).toBe(3);
    expect(component.success()).toContain('บันทึกอุปกรณ์');
  });

  it('shows assignment conflicts and prevents editing inactive assignments', () => {
    component.selected.set(activeOption.id);
    component.save();
    http.expectOne('/api/admin/rooms/1/equipment/4').flush(
      { errorCode: 'EQUIPMENT_UNAVAILABLE' },
      { status: 409, statusText: 'Conflict' },
    );
    expect(component.error()).toContain('ไม่พร้อมใช้งาน');

    component.items.set([inactiveAssignment]);
    component.edit(inactiveAssignment);
    expect(component.editing()).toBeNull();
    expect(component.available()).toEqual([activeOption]);
  });

  it('requires explicit removal and removes only the room assignment', () => {
    component.items.set([activeAssignment]);
    component.removing.set(activeAssignment);
    component.remove();
    http.expectOne({
      method: 'DELETE',
      url: '/api/admin/rooms/1/equipment/4',
    }).flush(null);

    loadPanel([]);
    expect(component.success()).toContain('นำอุปกรณ์ออก');
  });
});
