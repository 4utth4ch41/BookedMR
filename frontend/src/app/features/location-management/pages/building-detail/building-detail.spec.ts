import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';

import { BuildingDetail } from './building-detail';

describe('BuildingDetail', () => {
  let fixture: ComponentFixture<BuildingDetail>;
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [BuildingDetail],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({ id: '1' }) } },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(BuildingDetail);
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne('/api/admin/buildings/1').flush({
      id: 1,
      code: 'BLD-A',
      name: 'อาคาร A',
      description: null,
      displayOrder: 0,
      status: 'INACTIVE',
      effectiveStatus: 'INACTIVE',
      unavailableReason: 'BUILDING_INACTIVE',
      floorCount: 1,
      createdAt: '2026-12-25T00:00:00Z',
      updatedAt: '2026-12-25T00:00:00Z',
    });
    http.expectOne('/api/admin/buildings/1/floors').flush([
      {
        id: 10,
        buildingId: 1,
        code: 'FL-01',
        name: 'ชั้น 1',
        displayOrder: 0,
        status: 'ACTIVE',
        buildingStatus: 'INACTIVE',
        effectiveStatus: 'INACTIVE',
        unavailableReason: 'BUILDING_INACTIVE',
        createdAt: '2026-12-25T00:00:00Z',
        updatedAt: '2026-12-25T00:00:00Z',
      },
    ]);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('shows effective inactive reason when parent building is inactive', () => {
    const text = fixture.nativeElement.textContent;
    expect(text).toContain('FL-01');
    expect(text).toContain('อาคารปิด');
  });

  it('shows active booking count when floor deactivation returns 409', () => {
    const component = fixture.componentInstance;
    component.openStatusModal(component.floors()[0]);
    component.reason.set('ปิดปรับปรุงชั้น');
    component.confirmed.set(true);
    component.submitStatus();

    http.expectOne({ method: 'PATCH', url: '/api/admin/floors/10/status' })
      .flush({ errorCode: 'LOCATION_HAS_ACTIVE_BOOKINGS', activeBookingCount: 2 },
        { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();

    expect(component.statusError()).toContain('2');
  });
});
