// The maximum trip duration is set in hours and kept in minutes (RIA-96), within the platform's
// limits: from 15 minutes to 24 hours, in whole minutes.
const MINUTES_PER_HOUR = 60;
const MIN_MINUTES = 15;
const MAX_MINUTES = 24 * MINUTES_PER_HOUR;
const HOURS = /^\d{1,2}(?:[.,]\d{1,2})?$/;

/** Hours as a person types them ("2", "1.5", "1,5") in minutes, or null outside the limits. */
export function parseHoursToMinutes(text: string): number | null {
  const trimmed = text.trim();
  if (!HOURS.test(trimmed)) return null;
  const minutes = Number(trimmed.replace(',', '.')) * MINUTES_PER_HOUR;
  if (!Number.isInteger(minutes)) return null;
  return minutes >= MIN_MINUTES && minutes <= MAX_MINUTES ? minutes : null;
}

/** Minutes as hours to edit or read ("3", "1.5"; "1,5" in Portuguese). */
export function minutesAsHours(minutes: number, language: string): string {
  return new Intl.NumberFormat(language.startsWith('pt') ? 'pt-PT' : 'en-GB', {
    maximumFractionDigits: 2,
    useGrouping: false,
  }).format(minutes / MINUTES_PER_HOUR);
}
