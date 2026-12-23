import { HttpErrorResponse } from '@angular/common/http';

const AUTH_ERROR_MESSAGES: Readonly<Record<string, string>> = {
  INVALID_INPUT: 'กรุณาตรวจสอบข้อมูลที่กรอก',
  INVALID_TOKEN: 'ลิงก์ไม่ถูกต้องหรือหมดอายุแล้ว',
  PASSWORD_REJECTED: 'รหัสผ่านไม่ผ่านเงื่อนไขความปลอดภัย',
  INVALID_CREDENTIALS: 'ไม่สามารถเข้าสู่ระบบได้ กรุณาตรวจสอบข้อมูล',
  UNAUTHORIZED: 'กรุณาเข้าสู่ระบบใหม่',
  FORBIDDEN: 'คุณไม่มีสิทธิ์ดำเนินการนี้',
  CONFLICT: 'ไม่สามารถดำเนินการได้เนื่องจากข้อมูลขัดแย้งกัน',
  RATE_LIMITED: 'ดำเนินการบ่อยเกินไป กรุณาลองใหม่ภายหลัง',
  UNAVAILABLE: 'ระบบไม่พร้อมให้บริการชั่วคราว',
  INTERNAL_ERROR: 'เกิดข้อผิดพลาดภายในระบบ',
};

export function getAuthErrorMessage(error: unknown): string {
  if (!(error instanceof HttpErrorResponse)) {
    return 'เกิดข้อผิดพลาด กรุณาลองใหม่อีกครั้ง';
  }

  if (error.status === 0) {
    return 'ไม่สามารถเชื่อมต่อระบบได้ กรุณาตรวจสอบเครือข่าย';
  }

  const code = error.error?.error;

  if (
    typeof code === 'string' &&
    Object.hasOwn(AUTH_ERROR_MESSAGES, code)
  ) {
    return AUTH_ERROR_MESSAGES[code];
  }

  switch (error.status) {
    case 400:
      return AUTH_ERROR_MESSAGES['INVALID_INPUT'];
    case 401:
      return AUTH_ERROR_MESSAGES['UNAUTHORIZED'];
    case 403:
      return AUTH_ERROR_MESSAGES['FORBIDDEN'];
    case 409:
      return AUTH_ERROR_MESSAGES['CONFLICT'];
    case 429:
      return AUTH_ERROR_MESSAGES['RATE_LIMITED'];
    case 503:
      return AUTH_ERROR_MESSAGES['UNAVAILABLE'];
    default:
      return 'เกิดข้อผิดพลาด กรุณาลองใหม่ภายหลัง';
  }
}
