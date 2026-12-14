import { describe, expect, it } from 'vitest';
import type { ChartDataPoint, Goal } from '../types';
import { buildChartRows, buildChartSeries, IDEAL_PATH_KEY } from './chartSeries';

const goal = (id: number, name: string): Goal => ({
  id,
  name,
  unit: 'steps',
  active: true,
});

const goals = [goal(1, 'Walking'), goal(2, 'Reading')];

const point = (label: string, totals: Record<number, number>): ChartDataPoint => ({
  label,
  goals: { 1: 10, 2: 5 },
  totals,
  targets: {},
  // Backend sends the same ideal path per goal; the chart must not draw it twice.
  idealPaths: { 1: 50, 2: 50 },
  cumulativeRaw: { 1: 7000, 2: 35 },
  dailyRaw: { 1: 1000, 2: 5 },
});

describe('buildChartSeries', () => {
  it('defaults to one cumulative-percent line per goal plus one shared ideal path', () => {
    const series = buildChartSeries(goals, {
      showDailyProgress: false,
      showRawValues: false,
      showIdealPath: true,
    });

    expect(series.map((s) => s.key)).toEqual(['total_1', 'total_2', IDEAL_PATH_KEY]);
    expect(series.every((s) => s.yAxisId === 'left')).toBe(true);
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

  it('daily and raw overlays are labelled per goal and raw uses the right axis', () => {
    const series = buildChartSeries(goals, {
      showDailyProgress: true,
      showRawValues: true,
      showIdealPath: false,
    });

    expect(series.map((s) => [s.name, s.yAxisId])).toEqual([
      ['Walking', 'left'],
      ['Walking · daily', 'left'],
      ['Walking · raw', 'right'],
      ['Reading', 'left'],
      ['Reading · daily', 'left'],
      ['Reading · raw', 'right'],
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
  it('builds one shared ideal path from 0 to 100 across the window', () => {
    const rows = buildChartRows(
      [point('2026-12-01', { 1: 0, 2: 0 }), point('2026-12-02', { 1: 50, 2: 25 }), point('2026-12-03', { 1: 100, 2: 50 })],
      [1, 2]
    );

    expect(rows.map((row) => row[IDEAL_PATH_KEY])).toEqual([0, 50, 100]);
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
    // A single point has no window to span, so the ideal path stays at 0.
    expect(rows[0][IDEAL_PATH_KEY]).toBe(0);
  });
});
