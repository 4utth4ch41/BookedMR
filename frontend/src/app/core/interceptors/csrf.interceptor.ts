import { inject } from '@angular/core';

import { HttpErrorResponse, HttpInterceptorFn, HttpResponse } from '@angular/common/http';

import { defer, filter, firstValueFrom, from, switchMap } from 'rxjs';

import { AuthStateService } from '../auth/auth-state.service';
import { CsrfTokenService } from '../auth/csrf-token.service';
import { AuthOperationLockService } from '../auth/auth-operation-lock.service';
import { AUTH_LOCK_HELD } from './auth-request.context';
import { AuthGenerationService } from '../auth/auth-generation.service';
import { getApiPath, isPublicApi, isUnsafeMethod } from './api-request.utils';

export const csrfInterceptor: HttpInterceptorFn = (request, next) => {
  const path = getApiPath(request.url);

  if (path === null) {
    return next(request);
  }

  const lockHeld = request.context.get(AUTH_LOCK_HELD);
  const unsafe = isUnsafeMethod(request.method);

  const csrfRequest = request.method === 'GET' && path === '/api/auth/csrf';

  if (!unsafe && request.headers.has('X-XSRF-TOKEN')) {
    request = request.clone({ headers: request.headers.delete('X-XSRF-TOKEN') });
  }

  if (!unsafe && !csrfRequest) {
    return next(request);
  }

  const csrf = inject(CsrfTokenService);
  const lock = inject(AuthOperationLockService);
  const generation = inject(AuthGenerationService);
  const state = inject(AuthStateService);
  const expectedGeneration = generation.capture();
  const publicRequest = isPublicApi(request.method, request.url);
  // Public writes can use a shared cookie even without a local session.
  const sharedMarker = publicRequest && unsafe ? generation.sharedMarker() : null;

  const assertCurrent = () => {
    if (!unsafe) return;

    if (publicRequest) {
      if (
        generation.sharedMarker() === sharedMarker &&
        generation.capture() === expectedGeneration
      ) {
        return;
      }
    } else {
      const token = state.getValidAccessToken();
      if (
        generation.isCurrent(expectedGeneration) &&
        token &&
        request.headers.get('Authorization') === `Bearer ${token}`
      ) {
        return;
      }
    }

    throw new HttpErrorResponse({
      status: 401,
      statusText: 'Unauthorized',
      url: request.url,
      error: { error: 'UNAUTHORIZED' },
    });
  };

  const send = () => {
    if (!unsafe) {
      return next(request);
    }

    return csrf.getToken(true).pipe(
      switchMap((token) => {
        assertCurrent();

        return next(
          request.clone({
            setHeaders: {
              'X-XSRF-TOKEN': token,
            },
            withCredentials: true,
          }),
        );
      }),
    );
  };

  if (lockHeld) {
    return send();
  }

  return defer(() =>
    from(
      lock.run(async () => {
        assertCurrent();

        if (unsafe) {
          csrf.clearToken();
        }

        return firstValueFrom(send().pipe(filter((event) => event instanceof HttpResponse)));
      }),
    ),
  );
};
