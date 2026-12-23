import {
  ChangeDetectionStrategy,
  Component,
  inject,
  signal,
} from '@angular/core';

import {
  AbstractControl,
  FormBuilder,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';

import {
  LucideUserPlus,
  LucideInfo,
  LucideShieldCheck,
  LucideShieldAlert,
} from '@lucide/angular';

import { usernameValidators } from '../../../../core/auth/username.validators';
import {
  InvitationRequest,
  UserRole,
} from '../../../../core/auth/models/auth.models';

function nameValidator(
  control: AbstractControl,
): ValidationErrors | null {
  const value = String(control.value ?? '').trim();
  const length = Array.from(value).length;

  if (length === 0) {
    return { required: true };
  }

  if (length > 100) {
    return { maxlength: true };
  }

  return null;
}

function roleValidator(
  control: AbstractControl,
): ValidationErrors | null {
  return control.value === 'EMPLOYEE' ||
    control.value === 'ADMIN'
    ? null
    : { invalidRole: true };
}

@Component({
  selector: 'app-admin-invitations',
  imports: [
    ReactiveFormsModule,
    LucideUserPlus,
    LucideInfo,
    LucideShieldCheck,
    LucideShieldAlert,
  ],
  templateUrl: './admin-invitations.html',
  styleUrl: './admin-invitations.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AdminInvitations {
  private readonly fb = inject(FormBuilder);

  protected readonly preview =
    signal<InvitationRequest | null>(null);

  protected readonly invitationForm =
    this.fb.nonNullable.group({
      firstName: ['', [nameValidator]],
      lastName: ['', [nameValidator]],
      username: ['', usernameValidators],
      email: [
        '',
        [
          Validators.required,
          Validators.email,
          Validators.maxLength(254),
        ],
      ],
      role: this.fb.nonNullable.control<UserRole>(
        'EMPLOYEE',
        [roleValidator],
      ),
    });

  protected resetForm(): void {
    this.invitationForm.reset({
      firstName: '',
      lastName: '',
      username: '',
      email: '',
      role: 'EMPLOYEE',
    });

    this.preview.set(null);
  }

  protected onSubmit(): void {
    this.preview.set(null);
    this.invitationForm.markAllAsTouched();

    if (this.invitationForm.invalid) {
      return;
    }

    const value = this.invitationForm.getRawValue();

    this.preview.set({
      firstName: value.firstName.trim(),
      lastName: value.lastName.trim(),
      username: value.username.toLowerCase(),
      email: value.email,
      role: value.role,
    });
  }
}
