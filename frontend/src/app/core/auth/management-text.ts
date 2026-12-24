// Same bounds and ISO control-character exclusion as backend management validation.
export function validManagementText(value: string, min: number, max: number): boolean {
  const normalized = value.trim();
  const length = Array.from(normalized).length;
  return length >= min && length <= max && !/[\u0000-\u001f\u007f-\u009f]/.test(normalized);
}
