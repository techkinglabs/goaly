import { parseLocalDate } from './date';

/**
 * Subtle weekend shading for daily charts.
 *
 * Only short windows are shaded: once the visible window exceeds 30 days
 * the bands turn into noise, so year/all views get none. Areas are given
 * in day-index coordinates (point i sits at x = i) and extend half a day
 * either side, so a lone Saturday or Sunday at the window edge still
 * renders as a full-day band instead of a zero-width line.
 */
export const MAX_WEEKEND_SHADING_DAYS = 30;

export interface WeekendArea {
  /** Left edge in day-index coordinates (start index - 0.5). */
  x1: number;
  /** Right edge in day-index coordinates (end index + 0.5). */
  x2: number;
  /** First weekend date of the band, for React keys. */
  startLabel: string;
}

const DAY_MS = 24 * 60 * 60 * 1000;

export function weekendAreas(labels: readonly string[]): WeekendArea[] {
  if (labels.length === 0 || labels.length > MAX_WEEKEND_SHADING_DAYS) return [];

  const dates = labels.map(parseLocalDate);
  if (dates.some((d) => Number.isNaN(d.getTime()))) return [];

  // A sparse series can span more than 30 days with few points; that is
  // still a long window and stays unshaded.
  const spanDays = Math.round((dates[dates.length - 1].getTime() - dates[0].getTime()) / DAY_MS) + 1;
  if (spanDays > MAX_WEEKEND_SHADING_DAYS) return [];

  const areas: WeekendArea[] = [];
  let runStart: number | null = null;

  const flush = (endIndex: number) => {
    if (runStart === null) return;
    areas.push({ x1: runStart - 0.5, x2: endIndex + 0.5, startLabel: labels[runStart] });
    runStart = null;
  };

  dates.forEach((date, index) => {
    const day = date.getDay();
    const isWeekend = day === 0 || day === 6;
    if (!isWeekend) {
      flush(index - 1);
      return;
    }
    if (runStart === null) {
      runStart = index;
      return;
    }
    // Merge only truly consecutive days (Sat -> Sun), not two weekend
    // days separated by a gap in the series.
    const previous = dates[index - 1];
    if (Math.round((date.getTime() - previous.getTime()) / DAY_MS) !== 1) {
      flush(index - 1);
      runStart = index;
    }
  });
  flush(dates.length - 1);

  return areas;
}

/** Theme-aware fill: barely-there tint, never a prominent block. */
export function weekendFill(isDarkMode: boolean): { fill: string; fillOpacity: number } {
  return isDarkMode
    ? { fill: '#ffffff', fillOpacity: 0.035 }
    : { fill: '#64748b', fillOpacity: 0.05 };
}
