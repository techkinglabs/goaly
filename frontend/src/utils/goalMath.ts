/**
 * Pure goal math — no React, no I/O, so it is trivially unit-testable.
 *
 * Target semantics (shared with the backend chart):
 *  - A target covers a date when a target-history entry has
 *    `validFrom <= date <= validTo` (open-ended when `validTo` is unset).
 *    Dates with no covering entry are a pause.
 *  - The daily equivalent of a covering target depends on its period:
 *    DAY /1, WEEK /7, WORKWEEK /5 on Mon–Fri and 0 on Sat–Sun,
 *    WEEKEND /2 on Sat–Sun and 0 on Mon–Fri,
 *    MONTH /days-in-that-calendar-month, YEAR /days-in-that-calendar-year.
 *    A pause day's daily equivalent is 0.
 *  - Entries on a covered date count toward the percent numerator even
 *    when that date's daily equivalent is 0 (e.g. Saturday work on a
 *    WORKWEEK goal). Entries during a pause are excluded from the percent
 *    numerator but still count in raw totals.
 *  - A chart window's denominator is the sum of daily equivalents over
 *    every day of the window; there is no fallback target for days before
 *    the first history entry (no covering target = 0).
 */
import type { ChartRange, DailyEntry, Goal, TargetHistoryEntry } from '../types';
import {
  addDays,
  daysInMonth,
  parseLocalDate,
  startOfWeek,
  toLocalISODate,
  today,
  type ISODateString,
} from './date';

/**
 * Average period lengths, used only for generic equivalents previews
 * (MONTH/YEAR have no single exact length). Exact per-date math uses
 * `dailyTargetEquivalent`, never these averages.
 */
export const DAYS_PER_PERIOD: Record<string, number> = {
  DAY: 1,
  WEEK: 7,
  WORKWEEK: 5,
  WEEKEND: 2,
  MONTH: 30.4375,
  YEAR: 365.25,
};

const WEEKS_PER_YEAR = 365.25 / 7;

export interface PeriodEquivalents {
  day: number;
  week: number;
  month: number;
  year: number;
}

/**
 * Converts an "amount per period" into day/week/month/year equivalents.
 *
 * WORKWEEK and WEEKEND amounts are already one week's worth of work
 * (500/workweek and 200/weekend are both 100 per active day and 500/200
 * per calendar week — they are NOT scaled by 7/5 or 7/2). Month/year
 * extrapolate the weekly pace: year = week × 365.25/7, month = year/12.
 * For MONTH/YEAR inputs the day/week figures are averages
 * (30.4375/365.25 days); exact values for a concrete week come from
 * `weeklyTargetEquivalent`.
 */
export function derivePeriodEquivalents(value: number, period: string): PeriodEquivalents {
  const amount = Number.isFinite(value) ? value : 0;
  const p = (period || 'WEEK').toUpperCase();
  let day: number;
  let week: number;
  switch (p) {
    case 'DAY':
      day = amount;
      week = amount * 7;
      break;
    case 'WORKWEEK':
      day = amount / 5;
      week = amount;
      break;
    case 'WEEKEND':
      day = amount / 2;
      week = amount;
      break;
    case 'MONTH':
      day = amount / DAYS_PER_PERIOD.MONTH;
      week = day * 7;
      break;
    case 'YEAR':
      day = amount / DAYS_PER_PERIOD.YEAR;
      week = day * 7;
      break;
    case 'WEEK':
    default:
      day = amount / 7;
      week = amount;
      break;
  }
  const year = week * WEEKS_PER_YEAR;
  return { day, week, month: year / 12, year };
}

/** Local-midnight copy of `date` — all coverage comparisons are date-only. */
function dateOnly(date: Date): Date {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate());
}

function daysInCalendarYear(date: Date): number {
  const year = date.getFullYear();
  const isLeap = (year % 4 === 0 && year % 100 !== 0) || year % 400 === 0;
  return isLeap ? 366 : 365;
}

/**
 * Returns the target-history entry covering `date`: the entry with the
 * latest `validFrom` on or before `date` whose `validTo` (when set) is on
 * or after `date`. Returns `null` when no entry covers the date (pause,
 * before the first target, or no history at all).
 *
 * Comparison is date-only: a `date` carrying a time of day (e.g.
 * `new Date()` after midnight on the `validTo` day) still counts as that
 * calendar date.
 */
export function effectiveHistoryEntry(
  goal: Goal,
  date: Date
): TargetHistoryEntry | null {
  const history = goal.targetHistory;
  if (!history || history.length === 0 || Number.isNaN(date.getTime())) return null;
  const day = dateOnly(date);
  let best: TargetHistoryEntry | null = null;
  for (const entry of history) {
    const from = parseLocalDate(entry.validFrom);
    if (from > day) continue;
    const to = entry.validTo ? parseLocalDate(entry.validTo) : null;
    if (to !== null && day > to) continue;
    if (best === null || from > parseLocalDate(best.validFrom)) {
      best = entry;
    }
  }
  return best;
}

/** True when a target covers `date` (false = pause / no target yet). */
export function isTargetCovered(goal: Goal, date: Date): boolean {
  return effectiveHistoryEntry(goal, date) !== null;
}

/** Period (e.g. "WEEK") of the target-history entry valid at `date`. */
export function effectivePeriod(goal: Goal, date: Date): string {
  return effectiveHistoryEntry(goal, date)?.period ?? 'WEEK';
}

/**
 * Returns the effective target value (period amount) for `goal` at the current
 * date — i.e. the `targetValue` of the latest target-history entry valid today.
 */
export function effectiveGoalTarget(goal: Goal): number {
  return effectiveHistoryEntry(goal, today())?.targetValue ?? 0;
}

/**
 * Returns the effective period (e.g. "WEEK") for `goal` at the current date.
 */
export function effectiveGoalPeriod(goal: Goal): string | undefined {
  return effectiveHistoryEntry(goal, today())?.period;
}

/**
 * Derived week/month/year targets for a goal, from the target covering
 * today (all zero while paused). Generic equivalents — see
 * `derivePeriodEquivalents`.
 */
export function derivePeriodTargets(goal: Goal): PeriodEquivalents {
  const now = effectiveHistoryEntry(goal, today());
  const base = now?.targetValue ?? 0;
  const period = now?.period ?? 'WEEK';
  return derivePeriodEquivalents(base, period);
}

/**
 * Daily equivalent of one covering history entry on `date`, per the
 * semantics at the top of this file. `null` (pause) is 0.
 */
export function dailyEquivalentForEntry(
  entry: TargetHistoryEntry | null,
  date: Date
): number {
  if (!entry) return 0;
  const amount = Number.isFinite(entry.targetValue) ? entry.targetValue : 0;
  const day = dateOnly(date);
  const dow = day.getDay(); // 0 = Sunday … 6 = Saturday
  switch ((entry.period ?? 'WEEK').toUpperCase()) {
    case 'DAY':
      return amount;
    case 'WORKWEEK':
      return dow >= 1 && dow <= 5 ? amount / 5 : 0;
    case 'WEEKEND':
      return dow === 0 || dow === 6 ? amount / 2 : 0;
    case 'MONTH':
      return amount / daysInMonth(day);
    case 'YEAR':
      return amount / daysInCalendarYear(day);
    case 'WEEK':
    default:
      return amount / 7;
  }
}

/** Daily target equivalent for `goal` on `date`; 0 during a pause. */
export function dailyTargetEquivalent(goal: Goal, date: Date): number {
  return dailyEquivalentForEntry(effectiveHistoryEntry(goal, date), date);
}

/**
 * Amount one quick-add inserts: one *active* day's worth of the target
 * covering `date` (WORKWEEK /5 and WEEKEND /2 regardless of the weekday,
 * so quick-adding on a Saturday never inserts 0 for a workweek goal;
 * MONTH/YEAR use the actual calendar length containing `date`).
 * Zero when no target covers `date` (pause) — callers should treat that
 * as "nothing to quick-add" rather than inserting a 0 entry.
 */
export function quickAddDailyAmount(goal: Goal, date: Date = today()): number {
  const entry = effectiveHistoryEntry(goal, date);
  if (!entry) return 0;
  const amount = Number.isFinite(entry.targetValue) ? entry.targetValue : 0;
  const day = dateOnly(date);
  switch ((entry.period ?? 'WEEK').toUpperCase()) {
    case 'DAY':
      return amount;
    case 'WORKWEEK':
      return amount / 5;
    case 'WEEKEND':
      return amount / 2;
    case 'MONTH':
      return amount / daysInMonth(day);
    case 'YEAR':
      return amount / daysInCalendarYear(day);
    case 'WEEK':
    default:
      return amount / 7;
  }
}

/** Sum of daily equivalents over the inclusive date range [from, to]. */
export function sumDailyEquivalents(goal: Goal, from: Date, to: Date): number {
  let total = 0;
  for (let cursor = dateOnly(from); cursor <= dateOnly(to); cursor = addDays(cursor, 1)) {
    total += dailyTargetEquivalent(goal, cursor);
  }
  return total;
}

/**
 * Exact "this week" denominator: the sum of daily equivalents over
 * Monday–Sunday of the current week. Unlike the generic weekly
 * equivalent this honours actual month/year lengths, target changes and
 * pauses inside the week, and WORKWEEK/WEEKEND active days — so a
 * 500/workweek goal's denominator is 500, not 700. Zero when the whole
 * week is paused.
 */
export function weeklyTargetEquivalent(goal: Goal): number {
  const monday = startOfWeek(today());
  return sumDailyEquivalents(goal, monday, addDays(monday, 6));
}

/**
 * The period (e.g. weekly) target valid at `date`, honouring `targetHistory`.
 * Falls back to 0 when no history applies.
 */
export function effectivePeriodTarget(goal: Goal, date: Date): number {
  const entry = effectiveHistoryEntry(goal, date);
  return entry?.targetValue ?? 0;
}

/**
 * When saving a target with a `validTo` would leave a pause right after
 * it even though other coverage exists beyond that date, returns the
 * first pause date (`validTo` + 1 day); otherwise `null`.
 *
 * That happens when the candidate is inserted inside or before existing
 * later coverage and no other entry *starts* the day after `validTo`:
 * the surrounding target does not resume automatically, so the user must
 * add the next target themselves. Simply ending the last target (no
 * coverage beyond `validTo`) is an intentional pause/end and returns
 * `null`, as does a seamless hand-over to an entry starting the next day.
 * `excludeId` ignores the entry being edited.
 */
export function pauseStartAfterValidTo(
  history: readonly TargetHistoryEntry[] | undefined,
  candidate: { validFrom: ISODateString; validTo?: ISODateString | null },
  excludeId?: number
): ISODateString | null {
  if (!candidate.validTo || candidate.validTo < candidate.validFrom) return null;
  const others = (history ?? []).filter((entry) => entry.id !== excludeId);
  const dayAfter = toLocalISODate(addDays(parseLocalDate(candidate.validTo), 1));
  if (others.some((entry) => entry.validFrom === dayAfter)) return null;
  const hasLaterCoverage = others.some(
    (entry) => entry.validTo == null || entry.validTo > candidate.validTo!
  );
  return hasLaterCoverage ? dayAfter : null;
}

export interface WeeklyComparisonRange {
  thisWeekFrom: ISODateString;
  thisWeekTo: ISODateString;
  lastWeekFrom: ISODateString;
  /** Same weekday last week — not the full previous week. */
  lastWeekTo: ISODateString;
}

/**
 * Date ranges for the weekly-change comparison: this week is
 * Monday..today, last week is Monday..the same weekday last week, so a
 * partial current week is compared against the equally partial previous
 * one instead of a full week.
 */
export function weeklyComparisonRange(date: Date = today()): WeeklyComparisonRange {
  const day = dateOnly(date);
  const thisWeekStart = startOfWeek(day);
  const lastWeekStart = addDays(thisWeekStart, -7);
  return {
    thisWeekFrom: toLocalISODate(thisWeekStart),
    thisWeekTo: toLocalISODate(day),
    lastWeekFrom: toLocalISODate(lastWeekStart),
    lastWeekTo: toLocalISODate(addDays(day, -7)),
  };
}

const WEEKDAY_SHORT = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
const MONTH_SHORT = [
  'Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun',
  'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec',
];

/**
 * Short human label for a weekly-comparison range, e.g. `Mon 7 Dec` on a
 * Monday (a single day, not a week) or `Mon–Wed 7–9 Dec` mid-week. The
 * bare words "same point" hid which days were summed, so the stats tile
 * shows the actual dates instead.
 */
export function weeklyRangeLabel(from: ISODateString, to: ISODateString): string {
  const start = parseLocalDate(from);
  const end = parseLocalDate(to);
  const startDay = `${WEEKDAY_SHORT[start.getDay()]} ${start.getDate()}`;
  if (from === to) {
    return `${startDay} ${MONTH_SHORT[start.getMonth()]}`;
  }
  const weekdays = `${WEEKDAY_SHORT[start.getDay()]}–${WEEKDAY_SHORT[end.getDay()]}`;
  if (start.getFullYear() !== end.getFullYear()) {
    return (
      `${weekdays} ${start.getDate()} ${MONTH_SHORT[start.getMonth()]} ` +
      `${start.getFullYear()}–${end.getDate()} ${MONTH_SHORT[end.getMonth()]} ` +
      `${end.getFullYear()}`
    );
  }
  if (start.getMonth() !== end.getMonth()) {
    return (
      `${weekdays} ${start.getDate()} ${MONTH_SHORT[start.getMonth()]}–` +
      `${end.getDate()} ${MONTH_SHORT[end.getMonth()]}`
    );
  }
  return `${weekdays} ${start.getDate()}–${end.getDate()} ${MONTH_SHORT[end.getMonth()]}`;
}

export type WeeklyChange =
  | { kind: 'percent'; changePct: number }
  | { kind: 'absolute'; change: number }
  | { kind: 'none' };

/**
 * Week-over-week change. A percent against a zero base is meaningless,
 * so lastWeek = 0 with thisWeek > 0 is an absolute change, and
 * 0 vs 0 is no change at all.
 */
export function weeklyChange(thisWeek: number, lastWeek: number): WeeklyChange {
  if (lastWeek === 0) {
    return thisWeek > 0 ? { kind: 'absolute', change: thisWeek } : { kind: 'none' };
  }
  return { kind: 'percent', changePct: ((thisWeek - lastWeek) / lastWeek) * 100 };
}

/** Returns the ISO `YYYY-MM-DD` of the period-start date that contains `date`. */
export function periodStartForDate(date: Date, period?: string): string {
  const p = (period || 'WEEK').toUpperCase();
  let start: Date;
  switch (p) {
    case 'DAY':
      start = new Date(date);
      break;
    case 'WEEK':
    case 'WORKWEEK':
      start = startOfWeek(date);
      break;
    case 'WEEKEND':
      // Saturday of the week containing `date`.
      start = addDays(startOfWeek(date), 5);
      break;
    case 'MONTH':
      start = new Date(date.getFullYear(), date.getMonth(), 1);
      break;
    case 'YEAR':
      start = new Date(date.getFullYear(), 0, 1);
      break;
    default:
      start = startOfWeek(date);
  }
  return toLocalISODate(start);
}

/** True when `date` is the first day of a goal period (cadence start). */
export function isPeriodStart(date: Date, period?: string): boolean {
  const p = (period || 'WEEK').toUpperCase();
  const dow = date.getDay(); // 0 = Sunday … 6 = Saturday
  switch (p) {
    case 'DAY':
      return true;
    case 'WEEK':
    case 'WORKWEEK':
      return dow === 1; // Monday
    case 'WEEKEND':
      return dow === 6; // Saturday
    case 'MONTH':
      return date.getDate() === 1;
    case 'YEAR':
      return date.getMonth() === 0 && date.getDate() === 1;
    default:
      return dow === 1;
  }
}

/** Inclusive start date for a chart range, or `null` for "all time". */
export function rangeStartDate(range: ChartRange): Date | null {
  const base = today();
  switch (range) {
    case '7d':
      return addDays(base, -6);
    case '30d':
      return addDays(base, -29);
    case '365d':
      return addDays(base, -364);
    case 'week':
      return startOfWeek(base);
    case 'year':
      return new Date(base.getFullYear(), 0, 1);
    case 'all':
    default:
      return null;
  }
}

/**
 * Inclusive [from, to] window a chart range's denominator spans:
 * rolling ranges end today, "week" is the full Monday–Sunday week,
 * "year" the full calendar year, and "all" runs from the first entry
 * date to today. Without entries, "all" approximates the start with the
 * first target-history `validFrom` (the backend's `windowTargets` is the
 * primary source; this is only the fallback for older payloads).
 * Returns `null` when "all" has neither entries nor history.
 */
export function chartWindowBounds(
  goal: Goal,
  range: ChartRange,
  entries?: DailyEntry[]
): { from: Date; to: Date } | null {
  const base = today();
  switch (range) {
    case '7d':
      return { from: addDays(base, -6), to: base };
    case '30d':
      return { from: addDays(base, -29), to: base };
    case '365d':
      return { from: addDays(base, -364), to: base };
    case 'week': {
      const monday = startOfWeek(base);
      return { from: monday, to: addDays(monday, 6) };
    }
    case 'year':
      return {
        from: new Date(base.getFullYear(), 0, 1),
        to: new Date(base.getFullYear(), 11, 31),
      };
    case 'all':
    default: {
      if (entries && entries.length > 0) {
        const first = [...entries.map((entry) => entry.entryDate)].sort()[0];
        return { from: parseLocalDate(first), to: base };
      }
      const history = goal.targetHistory;
      if (!history || history.length === 0) return null;
      const firstValidFrom = history.reduce(
        (earliest, entry) => (entry.validFrom < earliest ? entry.validFrom : earliest),
        history[0].validFrom
      );
      return { from: parseLocalDate(firstValidFrom), to: base };
    }
  }
}

/**
 * The scaled target for a chart range: the constant denominator behind
 * the percent lines, i.e. the sum of daily equivalents over the whole
 * window (see `chartWindowBounds`). Pause days and days before the
 * first target contribute 0; a goal with no covering target in the
 * window has a denominator of 0.
 */
export function windowScaledTarget(goal: Goal, range: ChartRange, entries?: DailyEntry[]): number {
  const bounds = chartWindowBounds(goal, range, entries);
  if (!bounds) return 0;
  return sumDailyEquivalents(goal, bounds.from, bounds.to);
}

export interface ProgressPoint {
  entryDate: string;
  dailyProgress: number;
  dailyProgressRaw: number;
  cumulativeProgress: number;
  cumulativeProgressRaw: number;
}

const round1 = (value: number): number => Math.round(value * 10) / 10;

/**
 * Builds the cumulative progress series for one goal, with the same
 * semantics as the backend chart:
 *
 *  - the denominator is fixed for the whole window (sum of daily
 *    equivalents, see `windowScaledTarget`), so cumulative percent is
 *    monotonically non-decreasing;
 *  - entries on covered dates count toward the numerator even when the
 *    date's daily equivalent is 0; pause entries are excluded from the
 *    numerator but included in the raw totals;
 *  - every day in the window is plotted (gaps visible). "week" extends
 *    through Sunday; other ranges plot up to today even though the
 *    "year" denominator spans the full calendar year;
 *  - "all" starts at the first entry date; with no entries it is empty.
 */
export function buildProgressSeries(
  entries: DailyEntry[],
  goal: Goal,
  range: ChartRange
): ProgressPoint[] {
  if (range === 'all' && entries.length === 0) return [];

  const bounds = chartWindowBounds(goal, range, entries);
  if (!bounds) return [];
  const denominator = sumDailyEquivalents(goal, bounds.from, bounds.to);

  const valueByDate = new Map<string, number>();
  for (const entry of entries) {
    valueByDate.set(entry.entryDate, (valueByDate.get(entry.entryDate) ?? 0) + entry.actualValue);
  }

  const plotTo = range === 'week' ? bounds.to : today();
  const points: ProgressPoint[] = [];
  let percentTotal = 0;
  let rawTotal = 0;
  for (let cursor = dateOnly(bounds.from); cursor <= plotTo; cursor = addDays(cursor, 1)) {
    const key = toLocalISODate(cursor);
    const dayValue = valueByDate.get(key) ?? 0;
    const covered = isTargetCovered(goal, cursor);
    if (covered) percentTotal += dayValue;
    rawTotal += dayValue;
    points.push({
      entryDate: key,
      dailyProgress:
        covered && denominator > 0 ? round1((dayValue / denominator) * 100) : 0,
      dailyProgressRaw: dayValue,
      cumulativeProgress: denominator > 0 ? round1((percentTotal / denominator) * 100) : 0,
      cumulativeProgressRaw: rawTotal,
    });
  }
  return points;
}

/** Sums `actualValue`, guarding against nullish values. */
export function sumActual(entries: DailyEntry[]): number {
  return entries.reduce((sum, entry) => sum + (entry.actualValue ?? 0), 0);
}

/** Percent of target achieved; 0 when the target is missing/zero. */
export function dailyProgressPercent(actual: number, target: number): number {
  return target > 0 ? (actual / target) * 100 : 0;
}

/** Human-readable label for a goal period, e.g. "week" -> "Week". */
export function periodLabel(period?: string): string {
  if (!period) return '';
  return period.charAt(0).toUpperCase() + period.slice(1).toLowerCase();
}

/**
 * Progress-bar color, shared by goal list and detail: accent blue while
 * in progress, green once the target is reached. One rule, no rainbow
 * scale that reads as random colors in a long goal list.
 */
export function progressBarClass(percentage: number): string {
  return percentage >= 100 ? 'bg-green-500' : 'bg-blue-500';
}
