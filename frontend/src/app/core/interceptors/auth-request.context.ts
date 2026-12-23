import { HttpContextToken } from '@angular/common/http';

export const AUTH_LOCK_HELD =
  new HttpContextToken<boolean>(() => false);