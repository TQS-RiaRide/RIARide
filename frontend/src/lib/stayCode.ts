/**
 * Stay codes are 8 characters with no separators (the backend's StayCode); a guest may still type
 * them with spaces or hyphens, or in lower case.
 */
export function normalizeStayCode(value: string): string {
  return value.replace(/[\s-]/g, '').toUpperCase();
}
