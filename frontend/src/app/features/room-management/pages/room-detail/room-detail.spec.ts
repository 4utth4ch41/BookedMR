import { ComponentFixture, TestBed } from '@angular/core/testing';
import {
  ActivatedRoute,
  convertToParamMap,
  provideRouter,
} from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { BehaviorSubject } from 'rxjs';

import { RoomDetail } from './room-detail';
import { MeetingRoom } from '../../models/room.models';

describe('RoomDetail', () => {
  let fixture: ComponentFixture<RoomDetail>;
  let component: RoomDetail;
  let http: HttpTestingController;
  let params: BehaviorSubject<ReturnType<typeof convertToParamMap>>;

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
    status: 'INACTIVE',
    buildingStatus: 'ACTIVE',
    floorStatus: 'ACTIVE',
    effectiveStatus: 'INACTIVE',
    unavailableReason: null,
    createdAt: '2026-12-25T00:00:00Z',
    updatedAt: '2026-12-25T00:00:00Z',
  };

  beforeEach(async () => {
    params = new BehaviorSubject(convertToParamMap({ id: '1' }));
    await TestBed.configureTestingModule({
      imports: [RoomDetail],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: ActivatedRoute, useValue: { paramMap: params } },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(RoomDetail);
    component = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne('/api/admin/rooms/1').flush(room);
    fixture.detectChanges();
  });

  afterEach(() => {
    http.verify();
    vi.unstubAllGlobals();
  });

  it('rejects malformed route IDs without issuing an HTTP request', () => {
    params.next(convertToParamMap({ id: '01' }));
    fixture.detectChanges();

    expect(component.roomId()).toBeNull();
    expect(component.error()).toContain('ไม่ถูกต้อง');
    http.expectNone(req => req.url.startsWith('/api/admin/rooms/'));
  });

  it('cancels an old room request and only displays the latest route result', () => {
    params.next(convertToParamMap({ id: '2' }));
    const oldRequest = http.expectOne('/api/admin/rooms/2');
    params.next(convertToParamMap({ id: '3' }));
    expect(oldRequest.cancelled).toBe(true);

    http.expectOne('/api/admin/rooms/3').flush({ ...room, id: 3 });
    fixture.detectChanges();
    expect(component.room()?.id).toBe(3);
    expect(component.roomId()).toBe(3);
  });

  it('prevents tab changes while the detail view or image mutation is busy', () => {
    component.saving.set(true);
    component.selectTab('equipment');
    expect(component.activeTab()).toBe('general');

    component.saving.set(false);
    component.imageSaving.set(true);
    component.selectTab('hours');
    expect(component.activeTab()).toBe('general');
  });

  it('uploads and deletes images while revoking every temporary object URL', () => {
    const created: string[] = [];
    const revoked: string[] = [];
    const NativeUrl = globalThis.URL;
    vi.stubGlobal('URL', class extends NativeUrl {
      static override createObjectURL(): string {
        const value = `blob:room-${created.length + 1}`;
        created.push(value);
        return value;
      }

      static override revokeObjectURL(value: string): void {
        revoked.push(value);
      }
    });

    const input = {
      files: [new File(['image'], 'room.png', { type: 'image/png' })],
      value: 'room.png',
    } as unknown as HTMLInputElement;
    component.chooseImage(input);
    expect(input.value).toBe('');
    expect(component.preview()).toBe('blob:room-1');

    component.uploadImage();
    const upload = http.expectOne({
      method: 'PUT',
      url: '/api/admin/rooms/1/image',
    });
    expect(upload.request.body).toBe(input.files![0]);
    expect(upload.request.headers.get('Content-Type')).toBe('image/png');
    upload.flush({ roomId: 1, hasImage: true });

    http.expectOne('/api/admin/rooms/1/image').flush(
      new Blob(['jpeg'], { type: 'image/jpeg' }),
    );
    expect(component.room()?.hasImage).toBe(true);
    expect(component.image()).toBe('blob:room-2');
    expect(revoked).toContain('blob:room-1');

    component.confirmingDelete.set(true);
    component.removeImage();
    http.expectOne({
      method: 'DELETE',
      url: '/api/admin/rooms/1/image',
    }).flush({ roomId: 1, hasImage: false });

    expect(component.room()?.hasImage).toBe(false);
    expect(component.image()).toBe('');
    expect(component.confirmingDelete()).toBe(false);
    expect(revoked).toContain('blob:room-2');

    component.chooseImage({
      files: [new File(['next'], 'next.webp', { type: 'image/webp' })],
      value: '',
    } as unknown as HTMLInputElement);
    expect(component.preview()).toBe('blob:room-3');
    fixture.destroy();
    expect(revoked).toContain('blob:room-3');
  });
});
