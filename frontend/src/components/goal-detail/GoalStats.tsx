import React, { useMemo } from 'react';
import type { DailyEntry, Goal } from '../../types';
import {
  computeWeeklyChange,
  derivePeriodTargets,
  dailyProgressPercent,
  effectiveGoalTarget,
} from '../../utils/goalMath';
import { startOfWeek, today, parseLocalDate } from '../../utils/date';
import { formatNumber, formatPercent } from '../../utils/format';

interface GoalStatsProps {
  goal: Goal;
  entries: DailyEntry[];
}

/** Header + summary tiles for a goal. */
const GoalStats: React.FC<GoalStatsProps> = ({ goal, entries }) => {
  const totalActual = useMemo(() => {
    const weekStart = startOfWeek(today());
    const endOfToday = new Date(today());
    endOfToday.setHours(23, 59, 59, 999);
    return entries.reduce(
      (sum, entry) => {
        const date = parseLocalDate(entry.entryDate);
        return date >= weekStart && date <= endOfToday ? sum + entry.actualValue : sum;
      },
      0
    );
  }, [entries]);
  const weeklyChange = useMemo(() => computeWeeklyChange(entries), [entries]);
  const derived = useMemo(() => derivePeriodTargets(goal), [goal]);

  const goalTarget = effectiveGoalTarget(goal);
  const percentage = dailyProgressPercent(totalActual, goalTarget);
  const targetHit = goalTarget > 0 && totalActual >= goalTarget;

  return (
    <div className="pane-detail mb-6">
      <div className="mb-4 flex flex-col gap-1">
        <div className="flex items-center gap-3">
          <span
            className={`inline-block h-3 w-3 rounded-full ${goal.active ? 'bg-green-500' : 'bg-red-500'}`}
            title={goal.active ? 'Active' : 'Inactive'}
            aria-label={goal.active ? 'Active' : 'Inactive'}
          />
          <h2 className="text-2xl font-bold text-[var(--text-primary)]">{goal.name}</h2>
        </div>
        <p className="mt-1 text-[var(--text-secondary)]">{goal.description || 'No description'}</p>
      </div>

      <div className="mb-6 grid grid-cols-1 gap-4 md:grid-cols-2">
        <div className="stat-tile">
          <p className="text-sm text-[var(--text-muted)]">Progress</p>
          <p className="text-xl font-semibold text-[var(--text-primary)]">
            {formatPercent(percentage)}
          </p>
          <p className="mt-1 text-xs text-[var(--text-muted)]">
            Calculated from weekly target ({formatNumber(derived.week)} {goal.unit}/wk)
          </p>
        </div>
        <div className="stat-tile">
          <p className="text-sm text-[var(--text-muted)]">Delivered Target</p>
          <p className="text-xl font-semibold text-[var(--text-primary)]">
             {formatNumber(totalActual)} / {formatNumber(goalTarget)} {goal.unit}
          </p>
          <p
            className={`mt-1 text-xs ${
              targetHit ? 'text-green-600 dark:text-green-400' : 'text-[var(--text-muted)]'
            }`}
          >
            {formatPercent(percentage)} of target{' '}
            {targetHit ? '— Target reached ✅' : '— Not reached yet'}
          </p>
        </div>
      </div>

      <div className="mb-6 grid grid-cols-1 gap-6 md:grid-cols-2">
        <div className="stat-tile mb-0">
          <p className="mb-2 text-sm text-[var(--text-muted)]">Weekly Change</p>
          <div className="grid grid-cols-3 gap-2 text-center sm:gap-4">
            <div>
              <p className="text-xs text-[var(--text-muted)]">This Week</p>
              <p className="text-base font-semibold break-words sm:text-lg text-[var(--text-primary)]">
                {formatNumber(weeklyChange.thisWeek)} {goal.unit}
              </p>
            </div>
            <div>
              <p className="text-xs text-[var(--text-muted)]">Last Week</p>
              <p className="text-base font-semibold break-words sm:text-lg text-[var(--text-primary)]">
                {formatNumber(weeklyChange.lastWeek)} {goal.unit}
              </p>
            </div>
            <div>
              <p className="text-xs text-[var(--text-muted)]">Change</p>
              {weeklyChange.hasChange ? (
                <p
                  className={`text-lg font-semibold ${
                    weeklyChange.changePct >= 0
                      ? 'text-green-600 dark:text-green-400'
                      : 'text-red-600 dark:text-red-400'
                  }`}
                >
                  {weeklyChange.changePct >= 0 ? '+' : ''}
                  {formatPercent(weeklyChange.changePct)}
                  <span className="text-xs font-normal">
                    {' '}
                    ({weeklyChange.changePct >= 0 ? 'more' : 'less'} than last week)
                  </span>
                </p>
              ) : (
                <p className="text-base font-semibold break-words sm:text-lg text-[var(--text-primary)]">—</p>
              )}
            </div>
          </div>
        </div>

        <div className="stat-tile mb-0">
          <p className="mb-2 text-sm text-[var(--text-muted)]">Derived Targets</p>
          <div className="grid grid-cols-3 gap-2 text-center sm:gap-4">
            {(['week', 'month', 'year'] as const).map((period) => (
              <div key={period}>
                <p className="text-xs capitalize text-[var(--text-muted)]">Per {period}</p>
                <p className="text-base font-semibold break-words sm:text-lg text-[var(--text-primary)]">
                  {formatNumber(derived[period])} {goal.unit}
                </p>
              </div>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
};

export default React.memo(GoalStats);
