import { ComponentFixture, TestBed } from '@angular/core/testing';
import { AdminInvitations } from './admin-invitations';

describe('AdminInvitations', () => {
  let component: AdminInvitations;
  let fixture: ComponentFixture<AdminInvitations>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [AdminInvitations],
    }).compileComponents();

    fixture = TestBed.createComponent(AdminInvitations);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });
});
