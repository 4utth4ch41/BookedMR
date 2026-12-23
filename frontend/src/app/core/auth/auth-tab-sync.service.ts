import {
  inject,
  Injectable,
  DestroyRef,
} from '@angular/core';

import { Subject } from 'rxjs';

export type AuthTabEvent =
  | 'SESSION_INVALIDATED'
  | 'ACCOUNT_CHANGED';

@Injectable({
  providedIn: 'root',
})
export class AuthTabSyncService {
  private readonly destroyRef = inject(DestroyRef);

  private readonly events = new Subject<AuthTabEvent>();

  readonly events$ = this.events.asObservable();

  private readonly channel =
    typeof BroadcastChannel !== 'undefined'
      ? new BroadcastChannel('bookedmr-auth-events')
      : null;

  constructor() {
    if (this.channel) {
      this.channel.onmessage = event => {
        const message = event.data;

        if (
          message === 'SESSION_INVALIDATED' ||
          message === 'ACCOUNT_CHANGED'
        ) {
          this.events.next(message);
        }
      };
    }

    this.destroyRef.onDestroy(() => {
      this.channel?.close();
      this.events.complete();
    });
  }

  isSupported(): boolean {
    return this.channel !== null;
  }

  publish(event: AuthTabEvent): void {
    if (!this.channel) {
      throw new Error(
        'Authentication tab synchronization unavailable',
      );
    }

    this.channel.postMessage(event);
  }
}
