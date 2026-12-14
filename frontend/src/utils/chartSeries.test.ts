import { describe, expect, it } from 'vitest';
import type { ChartDataPoint, Goal } from '../types';
import {
  buildChartRows,
  buildChartSeries,
  idealKey,
  windowTargetForGoal,
} from './chartSeries';

const goal = (id: number, name: string): Goal => ({
  id,
  name,
  unit: 'steps',
  active: true,
});

const goals = [goal(1, 'Walking'), goal(2, 'Reading')];

const point = (
  label: string,
  totals: Record<number, number>,
  extra: Partial<ChartDataPoint> = {}
): ChartDataPoint => ({
  label,
  goals: { 1: 10, 2: 5 },
  totals,
  targets: {},
  idealPaths: { 1: 50, 2: 50 },
  cumulativeRaw: { 1: 7000, 2: 35 },
  dailyRaw: { 1: 1000, 2: 5 },
  ...extra,
});

describe('buildChartSeries', () => {
  it('defaults to one cumulative-percent line plus one ideal path per goal', () => {
    const series = buildChartSeries(goals, {
      showDailyProgress: false,
      showRawValues: false,
      showIdealPath: true,
    });

    expect(series.map((s) => s.key)).toEqual([
      'total_1',
      idealKey(1),
      'total_2',
      idealKey(2),
    ]);
    expect(series.every((s) => s.yAxisId === 'left')).toBe(true);
    expect(series.filter((s) => s.kind === 'ideal').map((s) => s.goalId)).toEqual([1, 2]);
  });

  it('legend contains goal names only, one entry per goal', () => {
    const series = buildChartSeries(goals, {
      showDailyProgress: true,
      showRawValues: true,
      showIdealPath: true,
    });

    expect(series.filter((s) => s.inLegend).map((s) => s.name)).toEqual([
      'Walking',
      'Reading',
    ]);
  });

  it('daily, raw and ideal overlays are labelled per goal and raw uses the right axis', () => {
    const series = buildChartSeries(goals, {
      showDailyProgress: true,
      showRawValues: true,
      showIdealPath: true,
    });

    expect(series.map((s) => [s.name, s.yAxisId])).toEqual([
      ['Walking', 'left'],
      ['Walking · daily', 'left'],
      ['Walking · raw', 'right'],
      ['Walking · ideal path', 'left'],
      ['Reading', 'left'],
      ['Reading · daily', 'left'],
      ['Reading · raw', 'right'],
      ['Reading · ideal path', 'left'],
    ]);
  });

  it('no ideal path when disabled or when no goal is visible', () => {
    expect(
      buildChartSeries(goals, {
        showDailyProgress: false,
        showRawValues: false,
        showIdealPath: false,
      }).some((s) => s.kind === 'ideal')
    ).toBe(false);
    expect(
      buildChartSeries([], {
        showDailyProgress: false,
        showRawValues: false,
        showIdealPath: true,
      })
    ).toEqual([]);
  });
});

describe('buildChartRows', () => {
  it('uses the backend per-goal idealPaths, not one shared index-linear line', () => {
    const rows = buildChartRows(
      [
        point('2026-12-01', { 1: 0, 2: 0 }, { idealPaths: { 1: 0, 2: 0 } }),
        // Workweek goal flat over the weekend, weekend goal jumping:
        // the two ideal paths genuinely differ mid-window.
        point('2026-12-02', { 1: 50, 2: 25 }, { idealPaths: { 1: 80, 2: 20 } }),
        point('2026-12-03', { 1: 100, 2: 50 }, { idealPaths: { 1: 100, 2: 100 } }),
      ],
      [1, 2]
    );

    expect(rows.map((row) => row[idealKey(1)])).toEqual([0, 80, 100]);
    expect(rows.map((row) => row[idealKey(2)])).toEqual([0, 20, 100]);
    expect(rows[1]).toMatchObject({ entryDate: '2026-12-02', total_1: 50, total_2: 25 });
  });

  it('keeps raw values in the row for the tooltip and defaults missing goals to 0', () => {
    const rows = buildChartRows([point('2026-12-01', { 1: 12 })], [1, 2]);

    expect(rows[0]).toMatchObject({
      total_1: 12,
      total_2: 0,
      cumRaw_1: 7000,
      dailyRaw_2: 5,
    });
  });

  it('a single point keeps its finite backend ideal value', () => {
    const rows = buildChartRows(
      [point('2026-12-01', { 1: 12 }, { idealPaths: { 1: 42.5, 2: 10 } })],
      [1, 2]
    );

    expect(rows[0][idealKey(1)]).toBe(42.5);
    expect(Number.isFinite(rows[0][idealKey(1)])).toBe(true);
  });

  it('missing idealPaths default to 0', () => {
    const rows = buildChartRows(
      [point('2026-12-01', { 1: 12 }, { idealPaths: {} })],
      [1]
    );
    expect(rows[0][idealKey(1)]).toBe(0);
  });
});

describe('windowTargetForGoal', () => {
  it('prefers the backend constant windowTargets over the fallback', () => {
    const data = [
      point('2026-12-01', {}, { windowTargets: { 1: 500, 2: 200 } }),
      point('2026-12-02', {}, { windowTargets: { 1: 500, 2: 200 } }),
    ];
    expect(windowTargetForGoal(data, 1, 999)).toBe(500);
    expect(windowTargetForGoal(data, 2, 999)).toBe(200);
  });

  it('falls back when windowTargets is absent (older payload)', () => {
    const data = [point('2026-12-01', {}), point('2026-12-02', {})];
    expect(windowTargetForGoal(data, 1, 999)).toBe(999);
    expect(windowTargetForGoal([], 1, 999)).toBe(999);
  });

  it('a backend denominator of 0 (paused window) is honoured, not replaced', () => {
    const data = [point('2026-12-01', {}, { windowTargets: { 1: 0 } })];
    expect(windowTargetForGoal(data, 1, 999)).toBe(0);
  });
});
