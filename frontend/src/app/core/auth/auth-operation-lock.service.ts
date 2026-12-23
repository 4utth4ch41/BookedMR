import { Injectable } from '@angular/core';

@Injectable({
  providedIn: 'root',
})
export class AuthOperationLockService {
  private readonly lockName = 'bookedmr-auth-operation';

  run<T>(operation: () => Promise<T>): Promise<T> {
    if (
      typeof navigator === 'undefined' ||
      !navigator.locks
    ) {
      return Promise.reject(
        new Error('Secure authentication coordination unavailable'),
      );
    }

    return navigator.locks.request(
      this.lockName,
      { mode: 'exclusive' },
      operation,
    );
  }
}
