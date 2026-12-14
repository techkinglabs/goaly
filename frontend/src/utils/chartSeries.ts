import type { ChartDataPoint, Goal } from '../types';

/**
 * Series model for the all-goals chart.
 *
 * The default view is deliberately one cumulative-percent line per goal:
 * percentages are comparable across goals, while raw values in different
 * units are not. Daily progress and cumulative raw values are opt-in
 * overlays. The ideal path is per goal (from the backend's `idealPaths`):
 * with WORKWEEK/WEEKEND targets, pauses and mid-window target changes it
 * is no longer one shared index-linear 0→100% line.
 */
export interface ChartSeriesOptions {
  showDailyProgress: boolean;
  showRawValues: boolean;
  showIdealPath: boolean;
}

export type ChartSeriesKind = 'cumulative' | 'daily' | 'raw' | 'ideal';

export interface ChartSeries {
  /** Recharts dataKey; also the row property built by buildChartRows. */
  key: string;
  kind: ChartSeriesKind;
  goalId: number;
  name: string;
  yAxisId: 'left' | 'right';
  /** Only cumulative series belong in the legend (one entry per goal). */
  inLegend: boolean;
}

export const cumulativeKey = (goalId: number): string => `total_${goalId}`;
export const dailyKey = (goalId: number): string => `goal_${goalId}`;
export const rawKey = (goalId: number): string => `cumRaw_${goalId}`;
export const idealKey = (goalId: number): string => `ideal_${goalId}`;

export function buildChartSeries(
  visibleGoals: readonly Goal[],
  options: ChartSeriesOptions
): ChartSeries[] {
  const series: ChartSeries[] = [];

  for (const goal of visibleGoals) {
    series.push({
      key: cumulativeKey(goal.id),
      kind: 'cumulative',
      goalId: goal.id,
      // Legend shows the goal name only — no repeated "Cumulative (...)".
      name: goal.name,
      yAxisId: 'left',
      inLegend: true,
    });
    if (options.showDailyProgress) {
      series.push({
        key: dailyKey(goal.id),
        kind: 'daily',
        goalId: goal.id,
        name: `${goal.name} · daily`,
        yAxisId: 'left',
        inLegend: false,
      });
    }
    if (options.showRawValues) {
      series.push({
        key: rawKey(goal.id),
        kind: 'raw',
        goalId: goal.id,
        name: `${goal.name} · raw`,
        yAxisId: 'right',
        inLegend: false,
      });
    }
    if (options.showIdealPath) {
      series.push({
        key: idealKey(goal.id),
        kind: 'ideal',
        goalId: goal.id,
        name: `${goal.name} · ideal path`,
        yAxisId: 'left',
        inLegend: false,
      });
    }
  }

  return series;
}

export type ChartRow = Record<string, string | number>;

/**
 * Flatten API points into Recharts rows. Raw values are always present in
 * the row (even when the raw lines are off) so the tooltip can show them
 * next to the cumulative percent; only enabled overlays get a line.
 * Ideal-path values come from the backend per goal — a single-point
 * window keeps the backend's finite value instead of dividing by
 * `length - 1`.
 */
export function buildChartRows(
  data: readonly ChartDataPoint[],
  visibleGoalIds: readonly number[]
): ChartRow[] {
  return data.map((point) => {
    const row: ChartRow = { entryDate: point.label };
    for (const id of visibleGoalIds) {
      row[cumulativeKey(id)] = point.totals[id] ?? 0;
      row[dailyKey(id)] = point.goals[id] ?? 0;
      row[rawKey(id)] = point.cumulativeRaw[id] ?? 0;
      row[`dailyRaw_${id}`] = point.dailyRaw[id] ?? 0;
      const ideal = point.idealPaths?.[id];
      row[idealKey(id)] = Number.isFinite(ideal) ? (ideal as number) : 0;
    }
    return row;
  });
}

/**
 * The window denominator for one goal: the backend's constant
 * `windowTargets` when present, otherwise `fallback` (the frontend's
 * aligned `windowScaledTarget`) for older payloads.
 */
export function windowTargetForGoal(
  data: readonly ChartDataPoint[],
  goalId: number,
  fallback: number
): number {
  for (const point of data) {
    const value = point.windowTargets?.[goalId];
    if (Number.isFinite(value)) return value as number;
  }
  return fallback;
}
