import { inject, Injectable } from '@angular/core';

import { AuthStateService } from './auth-state.service';
import { CsrfTokenService } from './csrf-token.service';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly state = inject(AuthStateService);
  private readonly csrf = inject(CsrfTokenService);

  readonly userId = this.state.userId;
  readonly role = this.state.role;
  readonly hasSession = this.state.hasSession;
  readonly isAdmin = this.state.isAdmin;
  readonly expiresAt = this.state.expiresAt;
  readonly sessionExpiresAt = this.state.sessionExpiresAt;

  clearLocalAuthentication(): void {
    this.state.clearSession();
    this.csrf.clearToken();
  }
}
