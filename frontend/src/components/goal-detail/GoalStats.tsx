import React, { useMemo } from 'react';
import type { Goal } from '../../types';
import type { WeeklySummary } from '../../hooks/useEntryPage';
import {
  derivePeriodTargets,
  dailyProgressPercent,
  weeklyChange,
  weeklyComparisonRange,
  weeklyRangeLabel,
  weeklyTargetEquivalent,
  progressBarClass,
} from '../../utils/goalMath';
import { formatNumber, formatPercent } from '../../utils/format';
import GoalStatusDot from '../ui/GoalStatusDot';

interface GoalStatsProps {
  goal: Goal;
  /** This/last week sums aggregated by the server; undefined while loading. */
  weeklySummary?: WeeklySummary;
}

/** Header + summary tiles for a goal. */
const GoalStats: React.FC<GoalStatsProps> = ({ goal, weeklySummary }) => {
  const thisWeekActual = weeklySummary?.thisWeek ?? 0;
  const lastWeekActual = weeklySummary?.lastWeek ?? 0;
  const change = useMemo(
    () => weeklyChange(thisWeekActual, lastWeekActual),
    [thisWeekActual, lastWeekActual]
  );
  const derived = useMemo(() => derivePeriodTargets(goal), [goal]);
  // Same ranges the weekly-summary query sums, shown as dates so it is
  // clear which days each total covers (on Monday: a single day each).
  const range = weeklyComparisonRange();
  const thisWeekLabel = weeklyRangeLabel(range.thisWeekFrom, range.thisWeekTo);
  const lastWeekLabel = weeklyRangeLabel(range.lastWeekFrom, range.lastWeekTo);

  const goalTarget = weeklyTargetEquivalent(goal);
  const percentage = dailyProgressPercent(thisWeekActual, goalTarget);
  const targetHit = goalTarget > 0 && thisWeekActual >= goalTarget;

  return (
    <div className="pane-detail mb-6">
      <div className="mb-4 flex flex-col gap-1">
        <div className="flex items-center gap-3">
          <GoalStatusDot active={goal.active} />
          <h2 className="text-2xl font-bold text-[var(--text-primary)]">{goal.name}</h2>
        </div>
        <p className="mt-1 text-[var(--text-secondary)]">{goal.description || 'No description'}</p>
      </div>

      <div className="stat-tile mb-3">
        <div className="flex flex-wrap items-baseline justify-between gap-2">
          <p className="text-sm text-[var(--text-muted)]">This week ({thisWeekLabel})</p>
          <p className="text-xl font-semibold text-[var(--text-primary)]">
            {formatNumber(thisWeekActual)} / {formatNumber(goalTarget)} {goal.unit}
            <span
              className={`ml-3 ${targetHit ? 'text-green-600 dark:text-green-400' : ''}`}
            >
              {formatPercent(percentage)}
            </span>
          </p>
        </div>
        <div
          className="progress-track mt-3 h-2 w-full"
          role="progressbar"
          aria-valuenow={Math.round(percentage)}
          aria-valuemin={0}
          aria-valuemax={100}
          aria-label={`${goal.name} weekly progress`}
        >
          <div
            className={`h-2 rounded-full ${progressBarClass(percentage)}`}
            style={{ width: `${Math.min(percentage, 100)}%` }}
          />
        </div>
        <p className="mt-2 text-sm text-[var(--text-muted)]">
          Last week ({lastWeekLabel}) {formatNumber(lastWeekActual)} {goal.unit}
          {change.kind === 'percent' ? (
            <>
              {' · '}
              <span
                className={
                  change.changePct >= 0
                    ? 'text-green-600 dark:text-green-400'
                    : 'text-red-600 dark:text-red-400'
                }
              >
                {change.changePct >= 0 ? '+' : ''}
                {formatPercent(change.changePct)}{' '}
                {change.changePct >= 0 ? 'more' : 'less'}
              </span>
            </>
          ) : change.kind === 'absolute' ? (
            <>
              {' · '}
              <span className="text-green-600 dark:text-green-400">
                +{formatNumber(change.change)} {goal.unit} more
              </span>
            </>
          ) : null}
          {targetHit ? ' · Target reached ✅' : ''}
        </p>
      </div>

      <p className="text-sm text-[var(--text-muted)]">
        Per week {formatNumber(derived.week)} {goal.unit} · Per month{' '}
        {formatNumber(derived.month)} {goal.unit} · Per year {formatNumber(derived.year)}{' '}
        {goal.unit}
      </p>
    </div>
  );
};

export default React.memo(GoalStats);
