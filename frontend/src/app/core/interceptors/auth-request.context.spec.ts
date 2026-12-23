import { HttpContext } from '@angular/common/http';
import { AUTH_LOCK_HELD } from './auth-request.context';

describe('Authentication Request Context', () => {
  it('should default to false', () => {
    const context = new HttpContext();

    expect(context.get(AUTH_LOCK_HELD)).toBe(false);
  });

  it('should support an explicitly held lock', () => {
    const context = new HttpContext()
      .set(AUTH_LOCK_HELD, true);

    expect(context.get(AUTH_LOCK_HELD)).toBe(true);
  });

  it('should isolate independent request contexts', () => {
    const first = new HttpContext()
      .set(AUTH_LOCK_HELD, true);

    const second = new HttpContext();

    expect(first.get(AUTH_LOCK_HELD)).toBe(true);
    expect(second.get(AUTH_LOCK_HELD)).toBe(false);
  });
});