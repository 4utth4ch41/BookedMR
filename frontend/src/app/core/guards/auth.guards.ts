import { inject } from '@angular/core';
import { CanActivateChildFn, CanActivateFn, Router } from '@angular/router';

import { AuthGenerationService } from '../auth/auth-generation.service';
import { AuthStateService } from '../auth/auth-state.service';

function hasCurrentSession(): boolean {
  const state = inject(AuthStateService);
  // Access-token rotation belongs to the HTTP interceptor.
  return (
    state.hasSession() && !state.isSessionExpired() && inject(AuthGenerationService).isCurrent()
  );
}

// Only concrete protected destinations may be carried through login.
const returnPaths = new Set([
  '/home',
  '/schedule',
  '/my-bookings',
  '/profile',
      '/change-password',
  '/admin/invitations',
  '/admin/users',
]);

function isSafeReturnUrl(url: string): boolean {
  const path = url.split(/[?#]/, 1)[0];
  if (!returnPaths.has(path)) return false;

  try {
    const decoded = decodeURIComponent(url);
    return !/[\\\u0000-\u001f\u007f]/.test(decoded) && !/[?&]returnUrl=/i.test(decoded);
  } catch {
    return false;
  }
}

export const authGuard: CanActivateChildFn = (_, state) => {
  if (hasCurrentSession()) return true;

  return inject(Router).createUrlTree(['/login'], {
    queryParams: isSafeReturnUrl(state.url) ? { returnUrl: state.url } : {},
  });
};

export const adminGuard: CanActivateFn = () =>
  inject(AuthStateService).isAdmin() || inject(Router).createUrlTree(['/home']);

export const guestGuard: CanActivateFn = (route) => {
  const router = inject(Router);
  if (hasCurrentSession()) return router.createUrlTree(['/home']);

  const targets = route.queryParamMap.getAll('returnUrl');
  if (targets.length === 0 || (targets.length === 1 && isSafeReturnUrl(targets[0]))) {
    return true;
  }

  return router.createUrlTree(['/login']);
};
