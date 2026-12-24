import {
  ApplicationConfig,
  inject,
  provideAppInitializer,
  provideBrowserGlobalErrorListeners,
} from '@angular/core';

import { provideRouter } from '@angular/router';

import { provideHttpClient, withInterceptors, withNoXsrfProtection } from '@angular/common/http';

import { AuthService } from './core/auth/auth.service';
import { routes } from './app.routes';
import { authorizationInterceptor } from './core/interceptors/authorization.interceptor';
import { csrfInterceptor } from './core/interceptors/csrf.interceptor';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes),
    // Resolve the cookie session before initial navigation runs any guards.
    provideAppInitializer(() => inject(AuthService).restoreSession()),
    provideHttpClient(
      withNoXsrfProtection(),
      withInterceptors([authorizationInterceptor, csrfInterceptor]),
    ),
  ],
};
