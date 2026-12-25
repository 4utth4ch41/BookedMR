import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';

import { EquipmentList } from './equipment-list';
import { Equipment, EquipmentPageResponse } from '../../models/equipment.models';

describe('EquipmentList', () => {
  let fixture: ComponentFixture<EquipmentList>;
  let component: EquipmentList;
  let http: HttpTestingController;

  const item: Equipment = {
    id: 4,
    code: 'DISPLAY',
    name: 'จอแสดงผล',
    description: null,
    status: 'ACTIVE',
    assignedRoomCount: 2,
    createdAt: '2026-12-25T00:00:00Z',
    updatedAt: '2026-12-25T00:00:00Z',
  };

  function page(content: Equipment[] = []): EquipmentPageResponse {
    return {
      content,
      page: 0,
      size: 10,
      totalElements: content.length,
      totalPages: 1,
    };
  }

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [EquipmentList],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    fixture = TestBed.createComponent(EquipmentList);
    component = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne('/api/admin/equipment?page=0&size=10')
      .flush({ ...page([item]), totalElements: 21, totalPages: 3 });
  });

  afterEach(() => {
    http.verify();
    vi.useRealTimers();
  });

  it('applies search, status and pagination query parameters', () => {
    component.search.set(' display ');
    component.status.set('ACTIVE');
    component.page.set(1);
    component.load();

    const request = http.expectOne(req => req.url === '/api/admin/equipment');
    expect(request.request.params.get('q')).toBe('display');
    expect(request.request.params.get('status')).toBe('ACTIVE');
    expect(request.request.params.get('page')).toBe('1');
    request.flush(page([item]));
  });

  it('validates equipment inputs and creates and updates normalized payloads', () => {
    component.openForm();
    component.code.set('bad code');
    component.name.set('จอใหม่');
    component.save();
    expect(component.formError()).toContain('ตรวจสอบรหัส');
    http.expectNone(req => req.method === 'POST' && req.url.endsWith('/equipment'));

    component.code.set(' projector ');
    component.name.set(' โปรเจกเตอร์ ');
    component.description.set(' ');
    component.save();
    const create = http.expectOne({ method: 'POST', url: '/api/admin/equipment' });
    expect(create.request.body).toEqual({
      code: 'PROJECTOR',
      name: 'โปรเจกเตอร์',
      description: null,
    });
    create.flush({ ...item, id: 5, code: 'PROJECTOR' });
    http.expectOne('/api/admin/equipment?page=0&size=10').flush(page([item]));

    component.openForm(item);
    component.name.set('จอใหม่');
    component.save();
    const update = http.expectOne({ method: 'PATCH', url: '/api/admin/equipment/4' });
    expect(update.request.body.name).toBe('จอใหม่');
    update.flush({ ...item, name: 'จอใหม่' });
    http.expectOne('/api/admin/equipment?page=0&size=10').flush(page([item]));
  });

  it('shows duplicate conflicts without closing the edit form', () => {
    component.openForm(item);
    component.name.set('จอซ้ำ');
    component.save();
    http.expectOne('/api/admin/equipment/4').flush(
      { errorCode: 'EQUIPMENT_DUPLICATE' },
      { status: 409, statusText: 'Conflict' },
    );

    expect(component.formOpen()).toBe(true);
    expect(component.formError()).toContain('ซ้ำ');
    http.expectNone('/api/admin/equipment?page=0&size=10');
  });

  it('requires confirmation and a valid reason before changing master status', () => {
    component.openStatus(item);
    component.reason.set('สั้น');
    component.saveStatus();
    expect(component.formError()).toContain('ยืนยันและระบุเหตุผล');
    http.expectNone('/api/admin/equipment/4/status');

    component.reason.set('เลิกใช้งานชั่วคราว');
    component.confirmed.set(true);
    component.saveStatus();
    const request = http.expectOne({
      method: 'PATCH',
      url: '/api/admin/equipment/4/status',
    });
    expect(request.request.body).toEqual({
      status: 'INACTIVE',
      reason: 'เลิกใช้งานชั่วคราว',
      confirmed: true,
    });
    request.flush(null, { status: 409, statusText: 'Conflict' });
    expect(component.formError()).toContain('ซ้ำ');
  });
});
