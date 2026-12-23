import { HttpErrorResponse } from '@angular/common/http';

import { getAuthErrorMessage } from './auth-error';

describe('Authentication error handling', () => {
  const cases = [
    ['INVALID_INPUT', 400, 'กรุณาตรวจสอบข้อมูลที่กรอก'],
    ['INVALID_TOKEN', 400, 'ลิงก์ไม่ถูกต้องหรือหมดอายุแล้ว'],
    ['PASSWORD_REJECTED', 400, 'รหัสผ่านไม่ผ่านเงื่อนไขความปลอดภัย'],
    ['INVALID_CREDENTIALS', 401, 'ไม่สามารถเข้าสู่ระบบได้ กรุณาตรวจสอบข้อมูล'],
    ['UNAUTHORIZED', 401, 'กรุณาเข้าสู่ระบบใหม่'],
    ['FORBIDDEN', 403, 'คุณไม่มีสิทธิ์ดำเนินการนี้'],
    ['CONFLICT', 409, 'ไม่สามารถดำเนินการได้เนื่องจากข้อมูลขัดแย้งกัน'],
    ['RATE_LIMITED', 429, 'ดำเนินการบ่อยเกินไป กรุณาลองใหม่ภายหลัง'],
    ['UNAVAILABLE', 503, 'ระบบไม่พร้อมให้บริการชั่วคราว'],
    ['INTERNAL_ERROR', 500, 'เกิดข้อผิดพลาดภายในระบบ'],
  ] as const;

  for (const [code, status, message] of cases) {
    it(`should translate ${code}`, () => {
      const error = new HttpErrorResponse({
        status,
        error: { error: code },
      });

      expect(getAuthErrorMessage(error)).toBe(message);
    });
  }

  it('should handle network errors', () => {
    const error = new HttpErrorResponse({
      status: 0,
    });

    expect(getAuthErrorMessage(error))
      .toBe('ไม่สามารถเชื่อมต่อระบบได้ กรุณาตรวจสอบเครือข่าย');
  });

  it('should handle non-HTTP errors safely', () => {
    expect(getAuthErrorMessage(
      new Error('internal sensitive details'),
    )).toBe('เกิดข้อผิดพลาด กรุณาลองใหม่อีกครั้ง');
  });

  it('should use HTTP status when the error code is unknown', () => {
    const error = new HttpErrorResponse({
      status: 403,
      error: { error: 'UNKNOWN_ERROR' },
    });

    expect(getAuthErrorMessage(error))
      .toBe('คุณไม่มีสิทธิ์ดำเนินการนี้');
  });

  it('should not expose raw backend error details', () => {
    const error = new HttpErrorResponse({
      status: 500,
      error: {
        error: 'internal database connection details',
      },
    });

    expect(getAuthErrorMessage(error))
      .toBe('เกิดข้อผิดพลาด กรุณาลองใหม่ภายหลัง');
  });

  it('should reject inherited object property names', () => {
    const error = new HttpErrorResponse({
      status: 500,
      error: { error: 'constructor' },
    });

    expect(getAuthErrorMessage(error))
      .toBe('เกิดข้อผิดพลาด กรุณาลองใหม่ภายหลัง');
  });
});
