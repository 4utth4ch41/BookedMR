const PUBLIC_ENDPOINTS = new Set([
  'GET /api/health',
  'GET /api/auth/csrf',
  'POST /api/auth/login',
  'POST /api/auth/refresh',
  'POST /api/auth/activate',
  'POST /api/auth/forgot-password',
  'POST /api/auth/reset-password',
]);

export function getApiPath(url: string): string | null {
  if (!url.startsWith('/api/') || url.includes('\\') || /[\u0000-\u0020\u007f]/.test(url)) {
    return null;
  }

  try {
    const parsed = new URL(url, 'https://bookedmr.invalid');

    const rawPath = url.split(/[?#]/, 1)[0];

    if (
      parsed.origin !== 'https://bookedmr.invalid' ||
      !parsed.pathname.startsWith('/api/') ||
      parsed.pathname !== rawPath ||
      /%|;|\/\//.test(rawPath) ||
      parsed.hash
    ) {
      return null;
    }

    return parsed.pathname;
  } catch {
    return null;
  }
}

export function isPublicApi(method: string, url: string): boolean {
  const path = getApiPath(url);

  return path !== null && PUBLIC_ENDPOINTS.has(`${method.toUpperCase()} ${path}`);
}

export function isUnsafeMethod(method: string): boolean {
  return !['GET', 'HEAD', 'OPTIONS', 'TRACE'].includes(method.toUpperCase());
}
