import { inject } from '@angular/core';

import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';

import { switchMap, tap, throwError } from 'rxjs';

import { AuthStateService } from '../auth/auth-state.service';
import { RefreshCoordinatorService } from '../auth/refresh-coordinator.service';
import { AuthGenerationService } from '../auth/auth-generation.service';

import { getApiPath, isPublicApi } from './api-request.utils';

export const authorizationInterceptor: HttpInterceptorFn = (request, next) => {
  if (getApiPath(request.url) === null) {
    return next(request);
  }

  if (isPublicApi(request.method, request.url)) {
    return next(
      request.clone({
        headers: request.headers.delete('Authorization'),
      }),
    );
  }

  const state = inject(AuthStateService);
  const refresh = inject(RefreshCoordinatorService);
  const generation = inject(AuthGenerationService);
  const expectedGeneration = generation.capture();

  const unauthorized = () =>
    new HttpErrorResponse({
      status: 401,
      statusText: 'Unauthorized',
      url: request.url,
      error: {
        error: 'UNAUTHORIZED',
      },
    });

  const isCurrent = () => generation.isCurrent(expectedGeneration) && !state.isSessionExpired();

  if (!isCurrent()) {
    if (generation.capture() === expectedGeneration) {
      refresh.invalidate();
    }

    return throwError(unauthorized);
  }

  const dispatch = (token: string) => {
    if (!isCurrent() || state.getValidAccessToken() !== token) {
      return throwError(unauthorized);
    }

    const checkResponse = () => {
      if (!isCurrent()) {
        throw unauthorized();
      }
    };

    return next(request.clone({ setHeaders: { Authorization: `Bearer ${token}` } })).pipe(
      tap({ next: checkResponse, error: checkResponse }),
    );
  };

  const token = state.getValidAccessToken();
  return !token || state.needsRefresh()
    ? refresh.refresh().pipe(switchMap(dispatch))
    : dispatch(token);
};
