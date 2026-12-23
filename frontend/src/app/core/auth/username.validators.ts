import { Validators } from '@angular/forms';

export const usernameValidators = [
  Validators.required,
  Validators.pattern(/^[A-Za-z0-9._-]{3,30}$/),
];
