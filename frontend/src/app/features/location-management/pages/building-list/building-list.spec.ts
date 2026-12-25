import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';

import { BuildingList } from './building-list';

describe('BuildingList', () => {
  let fixture: ComponentFixture<BuildingList>;
  let component: BuildingList;
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [BuildingList],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    fixture = TestBed.createComponent(BuildingList);
    component = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne('/api/admin/buildings').flush([
      {
        id: 1,
        code: 'BLD-A',
        name: 'อาคาร A',
        description: null,
        displayOrder: 0,
        status: 'ACTIVE',
        effectiveStatus: 'ACTIVE',
        unavailableReason: null,
        floorCount: 2,
        createdAt: '2026-12-25T00:00:00Z',
        updatedAt: '2026-12-25T00:00:00Z',
      },
    ]);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('renders loaded buildings', () => {
    expect(fixture.nativeElement.textContent).toContain('BLD-A');
    expect(fixture.nativeElement.textContent).toContain('อาคาร A');
  });

  it('shows active booking count when deactivation returns 409', () => {
    component.openStatusModal(component.buildings()[0]);
    component.reason.set('ปิดปรับปรุงอาคาร');
    component.confirmed.set(true);
    component.submitStatus();

    http.expectOne({ method: 'PATCH', url: '/api/admin/buildings/1/status' })
      .flush({ errorCode: 'LOCATION_HAS_ACTIVE_BOOKINGS', activeBookingCount: 3 },
        { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();

    expect(component.statusError()).toContain('3');
  });

  it('requires confirmation and 5-500 char reason before status change', () => {
    component.openStatusModal(component.buildings()[0]);
    component.reason.set('สั้น');
    component.confirmed.set(false);
    component.submitStatus();

    http.expectNone('/api/admin/buildings/1/status');
    expect(component.statusError()).toContain('5–500');
  });

  it('creates a building and reloads the list', () => {
    component.openCreate();
    component.code.set('BLD-B');
    component.name.set('อาคาร B');
    component.displayOrder.set(1);
    component.saveBuilding();

    const post = http.expectOne({ method: 'POST', url: '/api/admin/buildings' });
    expect(post.request.body).toEqual({
      code: 'BLD-B',
      name: 'อาคาร B',
      description: null,
      displayOrder: 1,
    });
    post.flush({
      id: 2,
      code: 'BLD-B',
      name: 'อาคาร B',
      description: null,
      displayOrder: 1,
      status: 'ACTIVE',
      effectiveStatus: 'ACTIVE',
      unavailableReason: null,
      floorCount: 0,
      createdAt: '2026-12-25T00:00:00Z',
      updatedAt: '2026-12-25T00:00:00Z',
    });

    http.expectOne('/api/admin/buildings').flush(component.buildings());
    expect(component.success()).toContain('เพิ่มอาคารสำเร็จ');
  });
});
