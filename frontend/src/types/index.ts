/** Shared domain model. Mirrors the backend DTOs. */
import type { ISODateString } from '../utils/date';

export const GOAL_PERIODS = ['YEAR', 'MONTH', 'WEEK', 'WORKWEEK', 'WEEKEND', 'DAY'] as const;
export type GoalPeriod = (typeof GOAL_PERIODS)[number];

export const TARGET_PERIODS = ['DAY', 'WEEK', 'WORKWEEK', 'WEEKEND', 'MONTH', 'YEAR'] as const;
export type TargetPeriod = (typeof TARGET_PERIODS)[number];

export const GOAL_PRIORITIES = ['HIGH', 'MEDIUM', 'LOW'] as const;
export type GoalPriority = (typeof GOAL_PRIORITIES)[number];

export const GOAL_PRIORITY_LABELS: Record<GoalPriority, string> = {
  HIGH: 'High',
  MEDIUM: 'Medium',
  LOW: 'Low',
};

export const GOAL_FILTERS = ['active', 'inactive', 'all'] as const;
export type GoalFilter = (typeof GOAL_FILTERS)[number];

export const CHART_RANGES = ['7d', '30d', '365d', 'week', 'year', 'all'] as const;
export type ChartRange = (typeof CHART_RANGES)[number];

export interface TargetHistoryEntry {
  id: number;
  goalId: number;
  validFrom: ISODateString;
  validTo?: ISODateString | null;
  targetValue: number;
  period?: GoalPeriod;
}

/** A label a goal can carry; a goal may have several tags at once. */
export interface Tag {
  id: number;
  name: string;
  /** Hex colour like #22c55e. */
  color: string;
}

export interface TagPayload {
  name: string;
  color: string;
}

export interface Goal {
  id: number;
  name: string;
  unit: string;
  /** Derived: manualActive AND a target covering today. Display/filter state. */
  active: boolean;
  /** Stored manual switch; edit forms must seed from this, not from derived active. */
  manualActive?: boolean;
  description?: string;
  /** Verbal priority; absent only from an older API/cache — treat as MEDIUM. */
  priority?: GoalPriority;
  targetHistory?: TargetHistoryEntry[];
  tags?: Tag[];
}

export interface DailyEntry {
  id: number;
  goalId: number;
  entryDate: ISODateString;
  actualValue: number;
  /** Snapshot of the effective target; null for entries recorded during a pause (no target in effect). */
  targetValue: number | null;
  note?: string | null;
  sourceEntryId?: number | null;
  activityMappingId?: number | null;
  generated?: boolean;
  /** Persisted opt-out: false means this entry must not count toward the mapped target goal. */
  countTowardTarget?: boolean | null;
}

/** Conversion rule: source-goal entries (in the source goal's unit) also count toward the target goal. */
export interface ActivityMapping {
  id: number;
  sourceGoalId: number;
  targetGoalId: number;
  coefficient: number;
  validFrom: ISODateString;
  enabled: boolean;
  generatedCount?: number;
  /** Free-text note, e.g. how the coefficient was derived. */
  description?: string | null;
}

export interface ActivityMappingPayload {
  sourceGoalId: number;
  targetGoalId: number;
  coefficient: number;
  validFrom: ISODateString;
  enabled: boolean;
  applyToExisting: boolean;
  description?: string | null;
}

export interface ChartDataPoint {
  label: string;
  goals: Record<number, number>;
  totals: Record<number, number>;
  targets: Record<number, number>;
  idealPaths: Record<number, number>;
  cumulativeRaw: Record<number, number>;
  dailyRaw: Record<number, number>;
  /**
   * Constant per-goal denominator for the whole window (sum of daily
   * target equivalents), repeated on every point. Optional only so
   * older payloads/tests without it still type-check; when absent the
   * frontend falls back to its own aligned `windowScaledTarget`.
   */
  windowTargets?: Record<number, number>;
}

/** Write models — `id` is server-assigned, so it is never part of a payload. */
export interface GoalPayload {
  name: string;
  unit: string;
  active: boolean;
  description?: string;
  initialTargetValue?: number;
  initialPeriod?: GoalPeriod;
  /**
   * Tag assignment. On update, omitting it leaves tags unchanged and an
   * empty array clears them; the goal form always sends the full set.
   */
  tagIds?: number[];
  /**
   * On create, omitting it defaults to MEDIUM; on update, omitting it
   * leaves the stored priority unchanged. The goal form always sends it.
   */
  priority?: GoalPriority;
}

export interface DailyEntryPayload {
  goalId: number;
  entryDate: ISODateString;
  actualValue: number;
  targetValue?: number | null;
  note?: string | null;
  countTowardTarget?: boolean;
}

export const CHART_RANGE_LABELS: Record<ChartRange, string> = {
  '7d': 'Last 7 days',
  '30d': 'Last 30 days',
  '365d': 'Last 365 days',
  week: 'This Week',
  year: 'This Year',
  all: 'All',
};

export const GOAL_FILTER_LABELS: Record<GoalFilter, string> = {
  active: 'Active',
  inactive: 'Inactive',
  all: 'All',
};

export const PERIOD_LABELS: Record<string, string> = {
  YEAR: 'Year',
  MONTH: 'Month',
  WEEK: 'Week',
  WORKWEEK: 'Workweek',
  WEEKEND: 'Weekend',
  DAY: 'Day',
};

export const GOAL_PERIOD_LABELS: Record<GoalPeriod, string> = {
  WEEK: 'Per Week',
  WORKWEEK: 'Per Workweek (5 days)',
  WEEKEND: 'Per Weekend (2 days)',
  MONTH: 'Per Month',
  YEAR: 'Per Year',
  DAY: 'Per Day',
};

/** Predefined unit options; anything else is entered as a custom unit. */
export const PREDEFINED_UNITS = ['km', 'min', 'hours', 'steps', 'kcal', 'protein'] as const;

/** Page envelope returned by paged list endpoints. */
export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export type EntrySortField = 'entryDate' | 'actualValue' | 'targetValue' | 'goalId';

export interface EntryPageParams {
  goalId?: number;
  dateFrom?: ISODateString;
  dateTo?: ISODateString;
  page: number;
  size: number;
  sortField: EntrySortField;
  sortDirection: 'asc' | 'desc';
}

/** Per-goal sums from GET /api/entries/totals. */
export interface EntryTotals {
  goalId: number;
  total: number;
  weekTotal: number;
}
