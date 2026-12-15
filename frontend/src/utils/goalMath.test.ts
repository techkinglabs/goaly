import { describe, it, expect, vi, beforeEach } from 'vitest';
import {
  buildProgressSeries,
  dailyTargetEquivalent,
  derivePeriodEquivalents,
  effectiveHistoryEntry,
  pauseStartAfterValidTo,
  periodStartForDate,
  progressBarClass,
  quickAddDailyAmount,
  weeklyChange,
  weeklyComparisonRange,
  weeklyRangeLabel,
  weeklyTargetEquivalent,
  windowScaledTarget,
} from './goalMath';
import type { DailyEntry, Goal, TargetHistoryEntry } from '../types';

const round1 = (value: number) => Math.round(value * 10) / 10;

const makeGoal = (overrides: Partial<Goal> = {}): Goal => ({
  id: 1,
  name: 'Read',
  unit: 'min',
  active: true,
  ...overrides,
});

const makeHistory = (from: string, targetValue: number, period: TargetHistoryEntry['period'] = 'WEEK'): TargetHistoryEntry => ({
  id: 1,
  goalId: 1,
  validFrom: from,
  targetValue,
  period,
});

const entry = (entryDate: string, actualValue: number): DailyEntry => ({
  id: 1,
  goalId: 1,
  entryDate,
  actualValue,
  targetValue: 60,
});

// Pin "today" to Sunday 2026-08-30 so a 7d window is Mon 2026-08-24 .. Sun 2026-08-30
// (one full week = one period target of 60).
const TODAY = new Date(2026, 7, 30);

describe('periodStartForDate', () => {
  it('returns Monday for a WEEK period', () => {
    expect(periodStartForDate(new Date(2026, 7, 25), 'WEEK')).toBe('2026-08-24');
  });
  it('returns day 1 of month for MONTH', () => {
    expect(periodStartForDate(new Date(2026, 7, 15), 'MONTH')).toBe('2026-08-01');
  });
  it('returns Jan 1 for YEAR', () => {
    expect(periodStartForDate(new Date(2026, 7, 15), 'YEAR')).toBe('2026-01-01');
  });
});

describe('buildProgressSeries 7d', () => {
  beforeEach(() => {
    vi.resetModules();
  });

  it('is continuous, 0 before the entry, and reaches ~27% on the entry day', async () => {
    vi.doMock('../utils/date', async (importOriginal) => {
      const actual = await importOriginal<typeof import('../utils/date')>();
      return {
        ...actual,
        today: () => {
          const d = new Date(TODAY);
          d.setHours(0, 0, 0, 0);
          return d;
        },
      };
    });

    const { buildProgressSeries: fn } = await import('./goalMath');
    const goal = makeGoal({ targetHistory: [makeHistory('2026-08-01', 60, 'WEEK')] });
    // Single entry on the last day of the window (Sunday).
    const entries = [entry('2026-08-30', 16)];

    const points = fn(entries, goal, '7d');

    expect(points.length).toBe(7);

    // Every day before the entry is 0 cumulative.
    for (let i = 0; i < 6; i++) {
      expect(points[i].cumulativeProgress).toBe(0);
    }

    const entryPoint = points[6];
    expect(entryPoint.dailyProgress).toBeGreaterThan(0);
    expect(entryPoint.cumulativeProgress).toBe(round1((16 / 60) * 100)); // 26.7 -> 27.0
    expect(entryPoint.cumulativeProgress).toBeGreaterThan(0);
  });

  it('7d window counts exactly one period target even when it straddles two calendar weeks', async () => {
    vi.doMock('../utils/date', async (importOriginal) => {
      const actual = await importOriginal<typeof import('../utils/date')>();
      return {
        ...actual,
        today: () => {
          const d = new Date(2026, 7, 31); // Monday — window is Tue 25 .. Mon 31
          d.setHours(0, 0, 0, 0);
          return d;
        },
      };
    });

    const { buildProgressSeries: fn } = await import('./goalMath');
    const goal = makeGoal({ targetHistory: [makeHistory('2026-08-01', 60, 'WEEK')] });
    // Entry on Tuesday (the first day of the window, in the prior calendar week).
    const entries = [entry('2026-08-25', 16)];

    const points = fn(entries, goal, '7d');

    expect(points.length).toBe(7);
    // The Tuesday entry is day 0 of the window: it is credited immediately.
    expect(points[0].cumulativeProgress).toBeGreaterThan(0);
    expect(points[0].dailyProgress).toBeGreaterThan(0);
    // After a full 7-day window, the denominator equals one week's target (60).
    // 16/60 = 26.7%. The line is non-decreasing (fixed denominator).
    expect(points[6].cumulativeProgress).toBe(round1((16 / 60) * 100));
    // The cumulative line never decreases.
    for (let i = 1; i < 7; i++) {
      expect(points[i].cumulativeProgress).toBeGreaterThanOrEqual(points[i - 1].cumulativeProgress);
    }
  });
});

function mockDate(date: Date) {
  vi.doMock('../utils/date', async (importOriginal) => {
    const actual = await importOriginal<typeof import('../utils/date')>();
    return {
      ...actual,
      today: () => {
        const d = new Date(date);
        d.setHours(0, 0, 0, 0);
        return d;
      },
    };
  });
}

describe('buildProgressSeries 30d', () => {
  beforeEach(() => {
    vi.resetModules();
  });

  it('scales denominator proportionally to elapsed days', async () => {
    // Today = 2026-08-30 (Sunday). 30d window = 2026-08-01 .. 2026-08-30.
    await mockDate(TODAY);

    const { buildProgressSeries: fn } = await import('./goalMath');
    const goal = makeGoal({ targetHistory: [makeHistory('2026-08-01', 60, 'WEEK')] });
    // Single entry on the last day of the window (Sunday).
    const entries = [entry('2026-08-30', 60)];

    const points = fn(entries, goal, '30d');

    // Window: 30 days (Aug 1 .. Aug 30), so 30 points.
    expect(points.length).toBe(30);

    // Each day adds 60/7 to the window target; after 30 days windowTarget = 60/7*30 ≈ 257.
    const expected = round1((60 / (60 / 7 * 30)) * 100);
    expect(points[29].cumulativeProgress).toBe(expected); // ~23.3
    // The cumulative line never decreases.
    for (let i = 1; i < 30; i++) {
      expect(points[i].cumulativeProgress).toBeGreaterThanOrEqual(points[i - 1].cumulativeProgress);
    }
  });

  it('accumulates both targets when target changes mid-window', async () => {
    // Today = 2026-08-30 (Sunday). 30d window = 2026-08-01 .. 2026-08-30.
    await mockDate(TODAY);

    const { buildProgressSeries: fn } = await import('./goalMath');
    const history: TargetHistoryEntry[] = [
      { id: 1, goalId: 1, validFrom: '2026-08-01', validTo: '2026-08-14', targetValue: 60, period: 'WEEK' },
      { id: 2, goalId: 1, validFrom: '2026-08-15', targetValue: 140, period: 'WEEK' },
    ];
    const goal = makeGoal({ targetHistory: history });
    // 60 units on Aug 1 + 140 units on Aug 15 = 200 total.
    const entries = [entry('2026-08-01', 60), entry('2026-08-15', 140)];

    const points = fn(entries, goal, '30d');

    // Days Aug 1-14 (14 days): 60/7 per day → 14 * 60/7 = 120
    // Days Aug 15-30 (16 days): 140/7 per day → 16 * 140/7 = 320
    // windowTarget = 440
    const expected = round1((200 / 440) * 100);
    expect(points[29].cumulativeProgress).toBe(expected); // ~45.5
  });

  it('counts days before history starts as 0, with no fallback target', async () => {
    // Today = 2026-08-30 (Sunday). 30d window = 2026-08-01 .. 2026-08-30.
    await mockDate(TODAY);

    const { buildProgressSeries: fn } = await import('./goalMath');
    // Goal created on Aug 25. Days before that have no covering target,
    // so they contribute 0 to the denominator (backend semantics).
    const goal = makeGoal({ targetHistory: [makeHistory('2026-08-25', 60, 'WEEK')] });
    const entries = [entry('2026-08-30', 10)];

    const points = fn(entries, goal, '30d');

    // Only Aug 25..30 (6 days) contribute 60/7 each: denominator ≈ 51.4.
    const expected = round1((10 / (6 * 60 / 7)) * 100);
    expect(points[29].cumulativeProgress).toBe(expected); // ~19.4
  });

  it('dailyProgress is relative to the window denominator, never exceeding cumulative', async () => {
    // Today = 2026-08-30 (Sunday). 30d window = 2026-08-01 .. 2026-08-30.
    await mockDate(TODAY);

    const { buildProgressSeries: fn } = await import('./goalMath');
    const history: TargetHistoryEntry[] = [
      { id: 1, goalId: 1, validFrom: '2026-08-01', validTo: '2026-08-14', targetValue: 60, period: 'WEEK' },
      { id: 2, goalId: 1, validFrom: '2026-08-15', targetValue: 140, period: 'WEEK' },
    ];
    const goal = makeGoal({ targetHistory: history });
    // 60 units on Aug 1 + 140 units on Aug 15 = 200 total.
    const entries = [entry('2026-08-01', 60), entry('2026-08-15', 140)];

    const points = fn(entries, goal, '30d');

    // windowTarget = 14*(60/7) + 16*(140/7) = 120 + 320 = 440
    // Aug 1: dailyProgress = 60/440 * 100 ≈ 13.6%
    const aug1 = points.find((p) => p.entryDate === '2026-08-01');
    expect(aug1?.dailyProgress).toBe(round1((60 / 440) * 100));

    // Aug 15: dailyProgress = 140/440 * 100 ≈ 31.8%
    const aug15 = points.find((p) => p.entryDate === '2026-08-15');
    expect(aug15?.dailyProgress).toBe(round1((140 / 440) * 100));

    // Daily progress for a day with an entry never exceeds cumulative progress.
    expect(aug1?.dailyProgress).toBeLessThanOrEqual(aug1?.cumulativeProgress ?? 0);
    expect(aug15?.dailyProgress).toBeLessThanOrEqual(aug15?.cumulativeProgress ?? 0);
  });
});

describe('effectiveHistoryEntry', () => {
  it('returns null when no history exists', () => {
    expect(effectiveHistoryEntry(makeGoal(), new Date(2026, 7, 30))).toBeNull();
  });

  it('honors validTo and skips expired entries', () => {
    const history: TargetHistoryEntry[] = [
      { id: 1, goalId: 1, validFrom: '2026-07-01', validTo: '2026-07-31', targetValue: 60, period: 'WEEK' },
      { id: 2, goalId: 1, validFrom: '2026-08-01', targetValue: 100, period: 'WEEK' },
    ];
    const goal = makeGoal({ targetHistory: history });

    // Before validTo of entry 1 → entry 1
    expect(effectiveHistoryEntry(goal, new Date(2026, 6, 15))?.targetValue).toBe(60);
    // On validTo date (inclusive) → entry 1 still valid
    expect(effectiveHistoryEntry(goal, new Date(2026, 6, 31))?.targetValue).toBe(60);
    // After validTo → entry 2 (which has no validTo)
    expect(effectiveHistoryEntry(goal, new Date(2026, 7, 15))?.targetValue).toBe(100);
  });

  it('returns the latest entry valid on the same date', () => {
    const history: TargetHistoryEntry[] = [
      { id: 1, goalId: 1, validFrom: '2026-08-01', targetValue: 60, period: 'WEEK' },
      { id: 2, goalId: 1, validFrom: '2026-08-15', targetValue: 140, period: 'WEEK' },
    ];
    const goal = makeGoal({ targetHistory: history });

    expect(effectiveHistoryEntry(goal, new Date(2026, 7, 10))?.targetValue).toBe(60);
    expect(effectiveHistoryEntry(goal, new Date(2026, 7, 20))?.targetValue).toBe(140);
    // On the exact validFrom of entry 2 → entry 2
    expect(effectiveHistoryEntry(goal, new Date(2026, 7, 15))?.targetValue).toBe(140);
  });
});

describe('windowScaledTarget', () => {
  beforeEach(() => {
    vi.resetModules();
  });

  it('returns the period target for the week range (no history gap)', async () => {
    await mockDate(TODAY);
    const { windowScaledTarget: fn } = await import('./goalMath');
    const goal = makeGoal({ targetHistory: [makeHistory('2026-08-01', 34, 'WEEK')] });
    // This week starts Aug 24 (Mon). Window = Aug 24..Aug 30 (7 days, 1 week).
    expect(fn(goal, 'week')).toBeCloseTo(34);
  });

  it('counts days before history starts as 0 (no fallback target)', async () => {
    await mockDate(TODAY);
    const { windowScaledTarget: fn } = await import('./goalMath');
    // Goal created Aug 25 — the week window starts Aug 24 (before history).
    const goal = makeGoal({ targetHistory: [makeHistory('2026-08-25', 60, 'WEEK')] });
    // Aug 24 contributes 0; Aug 25..30 contribute 60/7 each.
    expect(fn(goal, 'week')).toBeCloseTo(6 * 60 / 7);
  });

  it('returns proportional target for 30d range', async () => {
    await mockDate(TODAY);
    const { windowScaledTarget: fn } = await import('./goalMath');
    const goal = makeGoal({ targetHistory: [makeHistory('2026-08-01', 60, 'WEEK')] });
    // 30 days × 60/7 = 257.14
    expect(fn(goal, '30d')).toBeCloseTo(60 / 7 * 30);
  });

  it('returns 0 when no targetHistory exists', async () => {
    await mockDate(TODAY);
    const { windowScaledTarget: fn } = await import('./goalMath');
    const goal = makeGoal();
    // No covering target anywhere in the window → denominator 0.
    expect(fn(goal, '30d')).toBe(0);
    expect(fn(goal, 'week')).toBe(0);
    expect(fn(goal, 'all')).toBe(0);
  });

  it('returns full annual target for year range', async () => {
    await mockDate(TODAY);
    const { windowScaledTarget: fn } = await import('./goalMath');
    const goal = makeGoal({ targetHistory: [makeHistory('2026-01-01', 700, 'WEEK')] });
    // Per-day denominator: 365 days × 700/7 = 36,500 (not 52 Mondays × 700).
    expect(fn(goal, 'year')).toBeCloseTo(365 * 100);
  });

  it('returns annual target for all range (no entries passed)', async () => {
    await mockDate(TODAY);
    const { windowScaledTarget: fn } = await import('./goalMath');
    const goal = makeGoal({ targetHistory: [makeHistory('2026-01-01', 60, 'WEEK')] });
    // "all" with no entries approximates the start with the first history
    // validFrom (Jan 1) to today (Aug 30): 242 days × 60/7.
    expect(fn(goal, 'all')).toBeCloseTo(242 * 60 / 7);
  });

  it('returns all-range target matching first entry date', async () => {
    await mockDate(TODAY);
    const { windowScaledTarget: fn } = await import('./goalMath');
    const goal = makeGoal({ targetHistory: [makeHistory('2026-01-01', 60, 'WEEK')] });
    // Entries starting Aug 24 → window Aug 24..Aug 30 = 7 days × 60/7.
    const entries = [entry('2026-08-24', 60)];
    expect(fn(goal, 'all', entries)).toBeCloseTo(60);
  });

  it('counts a pause gap as 0, not the resumed target (all range)', async () => {
    // Paused all of February, resumed 2026-03-01 at 7000/week.
    await mockDate(new Date(2026, 2, 31));
    const { windowScaledTarget: fn } = await import('./goalMath');
    const history: TargetHistoryEntry[] = [
      { id: 1, goalId: 1, validFrom: '2026-01-01', validTo: '2026-01-31', targetValue: 7000, period: 'WEEK' },
      { id: 2, goalId: 1, validFrom: '2026-03-01', targetValue: 7000, period: 'WEEK' },
    ];
    const goal = makeGoal({ targetHistory: history });
    // Per-day: Jan (31 days) + Mar 1..31 (31 days) at 7000/7 = 1000/day;
    // February pause contributes 0. 62 × 1000 = 62,000.
    expect(fn(goal, 'all')).toBeCloseTo(62 * 1000);
  });

  it('counts a pause gap as 0 in the year range', async () => {
    await mockDate(new Date(2026, 2, 31));
    const { windowScaledTarget: fn } = await import('./goalMath');
    const history: TargetHistoryEntry[] = [
      { id: 1, goalId: 1, validFrom: '2026-01-01', validTo: '2026-01-31', targetValue: 7000, period: 'WEEK' },
      { id: 2, goalId: 1, validFrom: '2026-03-01', targetValue: 7000, period: 'WEEK' },
    ];
    const goal = makeGoal({ targetHistory: history });
    // Covered days: Jan 31 + Mar 1..Dec 31 (306) = 337 days × 1000.
    expect(fn(goal, 'year')).toBeCloseTo(337 * 1000);
  });
});

describe('buildProgressSeries all', () => {
  beforeEach(() => {
    vi.resetModules();
  });

  it('cumulative progress matches the unclamped numerator / window-denominator ratio', async () => {
    vi.doMock('../utils/date', async (importOriginal) => {
      const actual = await importOriginal<typeof import('../utils/date')>();
      return {
        ...actual,
        today: () => {
          const d = new Date(TODAY);
          d.setHours(0, 0, 0, 0);
          return d;
        },
      };
    });

    const { buildProgressSeries: fn } = await import('./goalMath');
    const goal = makeGoal({ targetHistory: [makeHistory('2026-08-01', 60, 'WEEK')] });
    // Entries within the "all" range (Aug 24 .. Aug 30, today=Sun Aug 30).
    const entries = [entry('2026-08-24', 40), entry('2026-08-26', 20)];

    const points = fn(entries, goal, 'all');

    // Window Aug 24..30 denominator = 7 days × 60/7 = 60.
    // After Aug 24 entry: runningTotal = 40 → cumulative = 40/60 * 100 ≈ 66.7%.
    const aug24 = points.find((p) => p.entryDate === '2026-08-24');
    expect(aug24?.cumulativeProgress).toBe(round1((40 / 60) * 100));

    // After Aug 26 entry: runningTotal = 60 → cumulative = 60/60 * 100 = 100%.
    const aug26 = points.find((p) => p.entryDate === '2026-08-26');
    expect(aug26?.cumulativeProgress).toBe(round1((60 / 60) * 100));

    // Days with no entry retain the same cumulative as the previous non-zero day.
    const aug25 = points.find((p) => p.entryDate === '2026-08-25');
    expect(aug25?.cumulativeProgress).toBe(aug24?.cumulativeProgress);
  });

  it('daily progress uses the same denominator as cumulativeProgress (all range)', async () => {
    vi.doMock('../utils/date', async (importOriginal) => {
      const actual = await importOriginal<typeof import('../utils/date')>();
      return {
        ...actual,
        today: () => {
          const d = new Date(TODAY);
          d.setHours(0, 0, 0, 0);
          return d;
        },
      };
    });

    const { buildProgressSeries: fn } = await import('./goalMath');
    const goal = makeGoal({ targetHistory: [makeHistory('2026-08-01', 60, 'WEEK')] });
    // 80 on Aug 24: denominator = 60, so both daily and cumulative = 80/60*100 ≈ 133.3%.
    const entries = [entry('2026-08-24', 80)];

    const points = fn(entries, goal, 'all');

    const aug24 = points.find((p) => p.entryDate === '2026-08-24');
    expect(aug24?.cumulativeProgress).toBe(round1((80 / 60) * 100));
    // dailyProgress uses the same window denominator as cumulative.
    expect(aug24?.dailyProgress).toBe(round1((80 / 60) * 100));
    expect(aug24?.dailyProgress).toBe(aug24?.cumulativeProgress);
  });

  it('plots all days from first entry to today (not just dates with entries)', async () => {
    vi.doMock('../utils/date', async (importOriginal) => {
      const actual = await importOriginal<typeof import('../utils/date')>();
      return {
        ...actual,
        today: () => {
          const d = new Date(TODAY);
          d.setHours(0, 0, 0, 0);
          return d;
        },
      };
    });

    const { buildProgressSeries: fn } = await import('./goalMath');
    const goal = makeGoal({ targetHistory: [makeHistory('2026-08-01', 60, 'WEEK')] });
    // Single entry on Aug 24 — but "all" should plot Aug 24 through Aug 30 (today).
    const entries = [entry('2026-08-24', 60)];

    const points = fn(entries, goal, 'all');

    // Should cover every day from Aug 24 to Aug 30 = 7 days.
    expect(points.length).toBe(7);
    expect(points[0].entryDate).toBe('2026-08-24');
    expect(points[6].entryDate).toBe('2026-08-30');
    // Days without entries show 0 raw value.
    expect(points[1].dailyProgressRaw).toBe(0);
    expect(points[1].cumulativeProgress).toBe(points[0].cumulativeProgress);
  });

  it('cumulative does not go down when a new period starts (all range)', async () => {
    vi.doMock('../utils/date', async (importOriginal) => {
      const actual = await importOriginal<typeof import('../utils/date')>();
      return {
        ...actual,
        today: () => {
          const d = new Date(TODAY); // Aug 30, 2026
          d.setHours(0, 0, 0, 0);
          return d;
        },
      };
    });

    const { buildProgressSeries: fn } = await import('./goalMath');
    const goal = makeGoal({ targetHistory: [makeHistory('2026-08-01', 60, 'WEEK')] });
    // 60 on Aug 3. The all range Aug 3–30 is 28 days, so the denominator
    // is 28 × 60/7 = 240.
    const entries = [entry('2026-08-03', 60)];

    const points = fn(entries, goal, 'all');

    // fixedAllTarget = 28 days × 60/7 = 240.
    const fixedAllTarget = 4 * 60;
    const aug3 = points.find((p) => p.entryDate === '2026-08-03');
    expect(aug3?.cumulativeProgress).toBe(round1((60 / fixedAllTarget) * 100));

    // On Aug 10 (no entry): numerator still 60, denominator still 240.
    // cumulative stays the same — it does NOT jump to 60/60 = 100%.
    const aug10 = points.find((p) => p.entryDate === '2026-08-10');
    expect(aug10?.cumulativeProgress).toBe(aug3?.cumulativeProgress);

    // cumulative is non-decreasing across the entire range.
    for (let i = 1; i < points.length; i++) {
      expect(points[i].cumulativeProgress).toBeGreaterThanOrEqual(points[i - 1].cumulativeProgress);
    }
  });
});

describe('buildProgressSeries year', () => {
  beforeEach(() => {
    vi.resetModules();
  });

  it('uses a fixed year denominator: large entry in first week is not stuck at hundreds of percent', async () => {
    vi.doMock('../utils/date', async (importOriginal) => {
      const actual = await importOriginal<typeof import('../utils/date')>();
      return {
        ...actual,
        today: () => {
          const d = new Date(2026, 7, 30); // Aug 30, 2026 (a Sunday)
          d.setHours(0, 0, 0, 0);
          return d;
        },
      };
    });

    const { buildProgressSeries: fn } = await import('./goalMath');
    // Weekly target of 700 over the full calendar year.
    const goal = makeGoal({ targetHistory: [makeHistory('2026-01-01', 700, 'WEEK')] });
    // 5000 in the first week (on the first Monday = 2026-01-05).
    const entries = [entry('2026-01-05', 5000)];

    const points = fn(entries, goal, 'year');

    // Per-day denominator: 365 days × 700/7 = 36,500.
    const fixedYearTarget = 365 * 100;
    const expected = round1((5000 / fixedYearTarget) * 100);

    const jan5 = points.find((p) => p.entryDate === '2026-01-05');
    expect(jan5?.cumulativeProgress).toBe(expected); // ~13.7, not 714+

    // Days before the entry are 0%.
    const jan1 = points.find((p) => p.entryDate === '2026-01-01');
    expect(jan1?.cumulativeProgress).toBe(0);

    // Days after the entry (no further entries) retain the same cumulative.
    const aug30 = points.find((p) => p.entryDate === '2026-08-30');
    expect(aug30?.cumulativeProgress).toBe(expected);
  });

  it('fixedYearTarget correctly sums historical + projected targets when target changes mid-year', async () => {
    vi.doMock('../utils/date', async (importOriginal) => {
      const actual = await importOriginal<typeof import('../utils/date')>();
      return {
        ...actual,
        today: () => {
          const d = new Date(2026, 7, 30); // Aug 30, 2026
          d.setHours(0, 0, 0, 0);
          return d;
        },
      };
    });

    const { buildProgressSeries: fn } = await import('./goalMath');
    // Target 700/week until Jun 30, then 1400/week from Jul 1.
    const history: TargetHistoryEntry[] = [
      { id: 1, goalId: 1, validFrom: '2026-01-01', validTo: '2026-06-30', targetValue: 700, period: 'WEEK' },
      { id: 2, goalId: 1, validFrom: '2026-07-01', targetValue: 1400, period: 'WEEK' },
    ];
    const goal = makeGoal({ targetHistory: history });
    // 5000 in the first week.
    const entries = [entry('2026-01-05', 5000)];

    const points = fn(entries, goal, 'year');

    // Per-day denominator: Jan 1–Jun 30 = 181 days × 100,
    // Jul 1–Dec 31 = 184 days × 200 → 18,100 + 36,800 = 54,900.
    const fixedYearTarget = 181 * 100 + 184 * 200;
    const expected = round1((5000 / fixedYearTarget) * 100);

    const jan5 = points.find((p) => p.entryDate === '2026-01-05');
    expect(jan5?.cumulativeProgress).toBe(expected);
    expect(jan5?.cumulativeProgress).toBeLessThan(15); // ~9.1%, not hundreds
  });
});


describe('progressBarClass', () => {
  it('is accent blue in progress and green once reached', () => {
    expect(progressBarClass(0)).toBe('bg-blue-500');
    expect(progressBarClass(67)).toBe('bg-blue-500');
    expect(progressBarClass(100)).toBe('bg-green-500');
    expect(progressBarClass(200)).toBe('bg-green-500');
  });
});

describe('derivePeriodEquivalents', () => {
  it('WORKWEEK 500 is 100/active day and 500/week, not 700/week', () => {
    const eq = derivePeriodEquivalents(500, 'WORKWEEK');
    expect(eq.day).toBe(100);
    expect(eq.week).toBe(500);
    // Month/year extrapolate the weekly pace.
    expect(eq.year).toBeCloseTo(500 * 365.25 / 7);
    expect(eq.month).toBeCloseTo(500 * 365.25 / 7 / 12);
  });

  it('WEEKEND 200 is 100/active day and 200/week, not 700/week', () => {
    const eq = derivePeriodEquivalents(200, 'WEEKEND');
    expect(eq.day).toBe(100);
    expect(eq.week).toBe(200);
    expect(eq.year).toBeCloseTo(200 * 365.25 / 7);
    expect(eq.month).toBeCloseTo(200 * 365.25 / 7 / 12);
  });

  it('DAY and WEEK keep the plain 7-day scaling', () => {
    expect(derivePeriodEquivalents(100, 'DAY')).toMatchObject({ day: 100, week: 700 });
    expect(derivePeriodEquivalents(700, 'WEEK')).toMatchObject({ day: 100, week: 700 });
    expect(derivePeriodEquivalents(700, 'WEEK').year).toBeCloseTo(700 * 365.25 / 7);
  });

  it('MONTH/YEAR generic equivalents use average lengths', () => {
    const month = derivePeriodEquivalents(3043.75, 'MONTH');
    expect(month.day).toBeCloseTo(100);
    expect(month.week).toBeCloseTo(700);
    expect(month.month).toBeCloseTo(3043.75);
    expect(month.year).toBeCloseTo(12 * 3043.75);

    const year = derivePeriodEquivalents(36525, 'YEAR');
    expect(year.day).toBeCloseTo(100);
    expect(year.week).toBeCloseTo(700);
    expect(year.month).toBeCloseTo(36525 / 12);
    expect(year.year).toBeCloseTo(36525);
  });
});

describe('dailyTargetEquivalent', () => {
  // Week of Mon 2026-08-24 .. Sun 2026-08-30.
  const mon = new Date(2026, 7, 24);
  const sat = new Date(2026, 7, 29);
  const sun = new Date(2026, 7, 30);
  const goalWith = (targetValue: number, period: TargetHistoryEntry['period']) =>
    makeGoal({ targetHistory: [makeHistory('2026-01-01', targetValue, period)] });

  it('WORKWEEK is /5 Mon-Fri and 0 on the weekend', () => {
    const goal = goalWith(500, 'WORKWEEK');
    expect(dailyTargetEquivalent(goal, mon)).toBe(100);
    expect(dailyTargetEquivalent(goal, sat)).toBe(0);
    expect(dailyTargetEquivalent(goal, sun)).toBe(0);
  });

  it('WEEKEND is /2 Sat-Sun and 0 on weekdays', () => {
    const goal = goalWith(200, 'WEEKEND');
    expect(dailyTargetEquivalent(goal, mon)).toBe(0);
    expect(dailyTargetEquivalent(goal, sat)).toBe(100);
    expect(dailyTargetEquivalent(goal, sun)).toBe(100);
  });

  it('MONTH uses the actual calendar month length', () => {
    const goal = goalWith(2800, 'MONTH');
    expect(dailyTargetEquivalent(goal, new Date(2026, 1, 10))).toBe(100); // Feb 2026: 28 days
    expect(dailyTargetEquivalent(goal, new Date(2026, 0, 10))).toBeCloseTo(2800 / 31);
    expect(dailyTargetEquivalent(goal, new Date(2028, 1, 10))).toBeCloseTo(2800 / 29); // leap Feb
  });

  it('YEAR uses the actual calendar year length', () => {
    const goal = goalWith(36500, 'YEAR');
    expect(dailyTargetEquivalent(goal, new Date(2026, 5, 15))).toBe(100); // 365 days
    expect(dailyTargetEquivalent(goal, new Date(2028, 5, 15))).toBeCloseTo(36500 / 366);
  });

  it('pause and pre-history days are 0', () => {
    const goal = makeGoal({
      targetHistory: [{ ...makeHistory('2026-01-01', 700), validTo: '2026-01-31' }],
    });
    expect(dailyTargetEquivalent(goal, new Date(2025, 11, 31))).toBe(0);
    expect(dailyTargetEquivalent(goal, new Date(2026, 0, 15))).toBe(100);
    expect(dailyTargetEquivalent(goal, new Date(2026, 1, 15))).toBe(0);
    expect(dailyTargetEquivalent(makeGoal(), mon)).toBe(0);
  });
});

describe('weeklyTargetEquivalent', () => {
  beforeEach(() => {
    vi.resetModules();
  });

  // Wednesday 2026-02-11; the whole Mon-Sun week is inside February
  // (28 days) of a 365-day year, so 100/day pace is exact in every period
  // except WORKWEEK (500) and WEEKEND (200), which are one week's worth.
  const cases: Array<[TargetHistoryEntry['period'], number, number]> = [
    ['DAY', 100, 700],
    ['WEEK', 700, 700],
    ['WORKWEEK', 500, 500],
    ['WEEKEND', 200, 200],
    ['MONTH', 2800, 700],
    ['YEAR', 36500, 700],
  ];
  for (const [period, targetValue, expected] of cases) {
    it(`sums daily equivalents Mon-Sun for a ${period} target`, async () => {
      await mockDate(new Date(2026, 1, 11));
      const { weeklyTargetEquivalent: fn } = await import('./goalMath');
      const goal = makeGoal({ targetHistory: [makeHistory('2020-01-01', targetValue, period)] });
      expect(fn(goal)).toBeCloseTo(expected, 6);
    });
  }

  it('uses actual month lengths when the week spans two months', async () => {
    // Wed 2026-01-28; week Mon Jan 26 .. Sun Feb 1.
    await mockDate(new Date(2026, 0, 28));
    const { weeklyTargetEquivalent: fn } = await import('./goalMath');
    const goal = makeGoal({ targetHistory: [makeHistory('2020-01-01', 3100, 'MONTH')] });
    // Jan 26-31: 6 × 3100/31 = 600; Feb 1: 3100/28.
    expect(fn(goal)).toBeCloseTo(600 + 3100 / 28, 6);
  });

  it('honours target changes and pauses inside the week', async () => {
    await mockDate(new Date(2026, 1, 11)); // Wed; week Mon Feb 9 .. Sun Feb 15
    const { weeklyTargetEquivalent: fn } = await import('./goalMath');
    const history: TargetHistoryEntry[] = [
      { id: 1, goalId: 1, validFrom: '2026-02-01', validTo: '2026-02-11', targetValue: 700, period: 'WEEK' },
      // Thu-Fri pause, then a WEEKEND target for Sat-Sun.
      { id: 2, goalId: 1, validFrom: '2026-02-14', targetValue: 200, period: 'WEEKEND' },
    ];
    const goal = makeGoal({ targetHistory: history });
    // Mon-Wed 3 × 100 + Thu-Fri 0 + Sat-Sun 2 × 100 = 500.
    expect(fn(goal)).toBeCloseTo(500, 6);
  });

  it('is zero when the whole week is paused', async () => {
    await mockDate(new Date(2026, 1, 11));
    const { weeklyTargetEquivalent: fn } = await import('./goalMath');
    const goal = makeGoal({
      targetHistory: [{ ...makeHistory('2020-01-01', 700), validTo: '2020-12-31' }],
    });
    expect(fn(goal)).toBe(0);
  });
});

describe('quickAddDailyAmount', () => {
  const sat = new Date(2026, 7, 29);
  const mon = new Date(2026, 7, 24);
  const goalWith = (targetValue: number, period: TargetHistoryEntry['period']) =>
    makeGoal({ targetHistory: [makeHistory('2026-01-01', targetValue, period)] });

  it('is 0 on zero-denominator days (WORKWEEK weekend, WEEKEND weekday)', () => {
    expect(quickAddDailyAmount(goalWith(500, 'WORKWEEK'), sat)).toBe(0);
    expect(quickAddDailyAmount(goalWith(200, 'WEEKEND'), mon)).toBe(0);
    expect(quickAddDailyAmount(goalWith(500, 'WORKWEEK'), mon)).toBe(100);
    expect(quickAddDailyAmount(goalWith(200, 'WEEKEND'), sat)).toBe(100);
  });

  it('uses actual month/year lengths', () => {
    expect(quickAddDailyAmount(goalWith(2800, 'MONTH'), new Date(2026, 1, 10))).toBe(100);
    expect(quickAddDailyAmount(goalWith(36500, 'YEAR'), new Date(2026, 5, 15))).toBe(100);
    expect(quickAddDailyAmount(goalWith(700, 'WEEK'), mon)).toBe(100);
    expect(quickAddDailyAmount(goalWith(100, 'DAY'), mon)).toBe(100);
  });

  it('is 0 during a pause and on/after the validTo day boundary is date-only', () => {
    const goal = makeGoal({
      targetHistory: [{ ...makeHistory('2026-01-01', 700), validTo: '2026-08-29' }],
    });
    // Late on the validTo day itself the target still covers today.
    expect(quickAddDailyAmount(goal, new Date(2026, 7, 29, 23, 59))).toBe(100);
    expect(quickAddDailyAmount(goal, new Date(2026, 7, 30))).toBe(0);
  });
});

describe('effectiveHistoryEntry date-only comparison', () => {
  it('a time of day on the validTo date still counts as covered', () => {
    const goal = makeGoal({
      targetHistory: [{ ...makeHistory('2026-08-01', 700), validTo: '2026-08-29' }],
    });
    expect(effectiveHistoryEntry(goal, new Date(2026, 7, 29, 0, 1))?.targetValue).toBe(700);
    expect(effectiveHistoryEntry(goal, new Date(2026, 7, 29, 23, 59))?.targetValue).toBe(700);
    expect(effectiveHistoryEntry(goal, new Date(2026, 7, 30, 0, 1))).toBeNull();
  });
});

describe('buildProgressSeries covered vs pause numerator', () => {
  beforeEach(() => {
    vi.resetModules();
  });

  it('Saturday work on a WORKWEEK goal counts toward the numerator', async () => {
    await mockDate(TODAY); // Sun 2026-08-30; week Mon Aug 24 .. Sun Aug 30
    const { buildProgressSeries: fn } = await import('./goalMath');
    const goal = makeGoal({ targetHistory: [makeHistory('2026-08-01', 500, 'WORKWEEK')] });
    const points = fn([entry('2026-08-29', 100)], goal, 'week'); // Saturday
    expect(points).toHaveLength(7);
    const sat = points.find((p) => p.entryDate === '2026-08-29');
    // Denominator 500 (Mon-Fri × 100); the covered Saturday entry counts.
    expect(sat?.cumulativeProgress).toBe(20);
    expect(sat?.dailyProgress).toBe(20);
    expect(sat?.cumulativeProgressRaw).toBe(100);
  });

  it('weekday work on a WEEKEND goal counts toward the numerator', async () => {
    await mockDate(TODAY);
    const { buildProgressSeries: fn } = await import('./goalMath');
    const goal = makeGoal({ targetHistory: [makeHistory('2026-08-01', 200, 'WEEKEND')] });
    const points = fn([entry('2026-08-24', 50)], goal, 'week'); // Monday
    const mon = points.find((p) => p.entryDate === '2026-08-24');
    expect(mon?.cumulativeProgress).toBe(25); // 50 / 200
    expect(mon?.cumulativeProgressRaw).toBe(50);
  });

  it('pause entries are excluded from the numerator but kept in raw', async () => {
    await mockDate(TODAY);
    const { buildProgressSeries: fn } = await import('./goalMath');
    const history: TargetHistoryEntry[] = [
      { id: 1, goalId: 1, validFrom: '2026-08-01', validTo: '2026-08-26', targetValue: 700, period: 'WEEK' },
      { id: 2, goalId: 1, validFrom: '2026-08-29', targetValue: 700, period: 'WEEK' },
    ];
    const goal = makeGoal({ targetHistory: history });
    // 100 covered (Mon), 100 during the Thu-Fri pause, 100 covered (Sat).
    const entries = [entry('2026-08-24', 100), entry('2026-08-27', 100), entry('2026-08-29', 100)];
    const points = fn(entries, goal, 'week');
    // Denominator: Mon-Wed + Sat-Sun = 5 × 100 = 500.
    const thu = points.find((p) => p.entryDate === '2026-08-27');
    expect(thu?.dailyProgress).toBe(0);
    expect(thu?.dailyProgressRaw).toBe(100);
    expect(thu?.cumulativeProgress).toBe(20); // only the covered 100 counts
    expect(thu?.cumulativeProgressRaw).toBe(200);
    const sun = points.find((p) => p.entryDate === '2026-08-30');
    expect(sun?.cumulativeProgress).toBe(40); // 200 covered / 500
    expect(sun?.cumulativeProgressRaw).toBe(300);
  });

  it('period type changes apply per day in the denominator', async () => {
    await mockDate(TODAY); // 7d window Mon Aug 24 .. Sun Aug 30
    const { buildProgressSeries: fn, windowScaledTarget: wst } = await import('./goalMath');
    const history: TargetHistoryEntry[] = [
      { id: 1, goalId: 1, validFrom: '2026-08-01', validTo: '2026-08-26', targetValue: 500, period: 'WORKWEEK' },
      { id: 2, goalId: 1, validFrom: '2026-08-27', targetValue: 200, period: 'WEEKEND' },
    ];
    const goal = makeGoal({ targetHistory: history });
    // Mon-Wed workweek 3 × 100; Thu-Fri weekend-type 0; Sat-Sun 2 × 100.
    expect(wst(goal, '7d')).toBeCloseTo(500);
    const points = fn([entry('2026-08-30', 250)], goal, '7d');
    expect(points[6].cumulativeProgress).toBe(50);
  });

  it('windowScaledTarget week/year for WORKWEEK and WEEKEND', async () => {
    await mockDate(TODAY);
    const { windowScaledTarget: fn } = await import('./goalMath');
    const workweek = makeGoal({ targetHistory: [makeHistory('2026-01-01', 500, 'WORKWEEK')] });
    const weekend = makeGoal({ targetHistory: [makeHistory('2026-01-01', 200, 'WEEKEND')] });
    expect(fn(workweek, 'week')).toBeCloseTo(500);
    expect(fn(weekend, 'week')).toBeCloseTo(200);
    // 2026 has 261 weekdays and 104 weekend days.
    expect(fn(workweek, 'year')).toBeCloseTo(261 * 100);
    expect(fn(weekend, 'year')).toBeCloseTo(104 * 100);
  });
});

describe('pauseStartAfterValidTo', () => {
  const history: TargetHistoryEntry[] = [
    { id: 1, goalId: 1, validFrom: '2026-01-01', targetValue: 700, period: 'WEEK' },
  ];

  it('warns when inserted inside existing open-ended coverage', () => {
    expect(
      pauseStartAfterValidTo(history, { validFrom: '2026-02-01', validTo: '2026-02-28' })
    ).toBe('2026-03-01');
  });

  it('warns when inserted before later coverage with a gap after validTo', () => {
    const later: TargetHistoryEntry[] = [
      { id: 1, goalId: 1, validFrom: '2026-04-01', targetValue: 700, period: 'WEEK' },
    ];
    expect(
      pauseStartAfterValidTo(later, { validFrom: '2026-02-01', validTo: '2026-02-28' })
    ).toBe('2026-03-01');
  });

  it('no warning for a seamless hand-over starting the day after validTo', () => {
    const later: TargetHistoryEntry[] = [
      { id: 1, goalId: 1, validFrom: '2026-03-01', targetValue: 700, period: 'WEEK' },
    ];
    expect(
      pauseStartAfterValidTo(later, { validFrom: '2026-02-01', validTo: '2026-02-28' })
    ).toBeNull();
  });

  it('no warning when simply ending the last target', () => {
    expect(
      pauseStartAfterValidTo(history, { validFrom: '2026-01-01', validTo: '2026-02-28' }, 1)
    ).toBeNull();
    expect(
      pauseStartAfterValidTo([], { validFrom: '2026-02-01', validTo: '2026-02-28' })
    ).toBeNull();
  });

  it('no warning without validTo', () => {
    expect(pauseStartAfterValidTo(history, { validFrom: '2026-02-01' })).toBeNull();
    expect(
      pauseStartAfterValidTo(history, { validFrom: '2026-02-01', validTo: null })
    ).toBeNull();
  });

  it('edit: extending validTo into the next entry warns, excluding itself', () => {
    const two: TargetHistoryEntry[] = [
      { id: 1, goalId: 1, validFrom: '2026-01-01', validTo: '2026-01-31', targetValue: 700, period: 'WEEK' },
      { id: 2, goalId: 1, validFrom: '2026-02-01', targetValue: 700, period: 'WEEK' },
    ];
    // Unchanged edit: next starts the day after validTo — no warning.
    expect(
      pauseStartAfterValidTo(two, { validFrom: '2026-01-01', validTo: '2026-01-31' }, 1)
    ).toBeNull();
    // Extended into February: nothing starts Mar 1 — pause follows.
    expect(
      pauseStartAfterValidTo(two, { validFrom: '2026-01-01', validTo: '2026-02-28' }, 1)
    ).toBe('2026-03-01');
  });
});

describe('weeklyComparisonRange / weeklyChange', () => {
  it('last week ends on the same weekday last week', () => {
    // Wednesday 2026-08-26.
    expect(weeklyComparisonRange(new Date(2026, 7, 26))).toEqual({
      thisWeekFrom: '2026-08-24',
      thisWeekTo: '2026-08-26',
      lastWeekFrom: '2026-08-17',
      lastWeekTo: '2026-08-19',
    });
    // Monday: both ranges are a single Monday.
    expect(weeklyComparisonRange(new Date(2026, 7, 24))).toEqual({
      thisWeekFrom: '2026-08-24',
      thisWeekTo: '2026-08-24',
      lastWeekFrom: '2026-08-17',
      lastWeekTo: '2026-08-17',
    });
    // Sunday: full week vs full week.
    expect(weeklyComparisonRange(new Date(2026, 7, 30)).lastWeekTo).toBe('2026-08-23');
  });

  it('range label names the actual days summed', () => {
    // Monday: a single day, not a week.
    expect(weeklyRangeLabel('2026-12-07', '2026-12-07')).toBe('Mon 7 Dec');
    expect(weeklyRangeLabel('2026-12-14', '2026-12-14')).toBe('Mon 14 Dec');
    // Mid-week, same month.
    expect(weeklyRangeLabel('2026-12-07', '2026-12-09')).toBe('Mon–Wed 7–9 Dec');
    // Across a month boundary.
    expect(weeklyRangeLabel('2026-11-30', '2026-12-02')).toBe('Mon–Wed 30 Nov–2 Dec');
    // Across a year boundary.
    expect(weeklyRangeLabel('2025-12-29', '2026-01-01')).toBe(
      'Mon–Thu 29 Dec 2025–1 Jan 2026'
    );
  });

  it('zero base is absolute, both zero is no change', () => {
    expect(weeklyChange(50, 0)).toEqual({ kind: 'absolute', change: 50 });
    expect(weeklyChange(0, 0)).toEqual({ kind: 'none' });
    expect(weeklyChange(150, 100)).toEqual({ kind: 'percent', changePct: 50 });
    expect(weeklyChange(0, 100)).toEqual({ kind: 'percent', changePct: -100 });
  });
});
