import React, { Suspense, lazy, useCallback, useEffect, useState } from 'react';
import type { ChartRange, DailyEntry, DailyEntryPayload, Goal } from '../types';
import { useTargetHistory } from '../hooks/useTargetHistory';
import { useEntryPage, useGoalWeeklySummary } from '../hooks/useEntryPage';
import { useAsyncAction } from '../hooks/useAsyncAction';
import { quickAddDailyAmount } from '../utils/goalMath';
import { today, todayISO } from '../utils/date';
import GoalEntriesTable, { type InlineEntryValues } from './goal-detail/GoalEntriesTable';
// Lazy: the progress chart pulls in Recharts. Splitting it out keeps the
// initial bundle free of the charting library until a goal detail opens.
const GoalProgressChart = lazy(() => import('./goal-detail/GoalProgressChart'));
import GoalStats from './goal-detail/GoalStats';
import GoalTargetHistory from './goal-detail/GoalTargetHistory';

interface GoalDetailProps {
  goal: Goal;
  isDarkMode: boolean;
  onCreateEntry: (payload: DailyEntryPayload) => Promise<unknown>;
  onUpdateEntry: (id: number, payload: DailyEntryPayload) => Promise<unknown>;
  onDeleteEntry: (id: number) => void | Promise<unknown>;
  onGoalUpdated?: (goal: Goal) => void;
  isMutatingEntry?: boolean;
  deletingEntryId?: number | null;
}

/**
 * Composition root for the goal detail pane. `goal` is a required prop and
 * the parent renders the empty state, so every hook here runs
 * unconditionally.
 */
const GoalDetail: React.FC<GoalDetailProps> = ({
  goal,
  isDarkMode,
  onCreateEntry,
  onUpdateEntry,
  onDeleteEntry,
  onGoalUpdated,
  isMutatingEntry = false,
  deletingEntryId = null,
}) => {
  const [range, setRange] = useState<ChartRange>('week');
  const runAction = useAsyncAction();

  const { addTarget, updateTarget, deleteTarget, isAdding, isUpdating, isDeleting } =
    useTargetHistory(goal.id, onGoalUpdated);

  // Only the visible page of this goal's entries is fetched (newest
  // first); stats come from server-side aggregates, not entry rows.
  const [entriesPage, setEntriesPage] = useState(0);
  const entriesPageSize = 20;
  const entriesQuery = useEntryPage({
    goalId: goal.id,
    page: entriesPage,
    size: entriesPageSize,
    sortField: 'entryDate',
    sortDirection: 'desc',
  });
  const weeklySummaryQuery = useGoalWeeklySummary(goal.id);

  // Deleting the last row of the last page shrinks totalPages below the
  // current page; step back instead of showing an empty page.
  const entriesTotalPages = entriesQuery.data?.totalPages ?? 1;
  useEffect(() => {
    if (entriesQuery.data && entriesTotalPages > 0 && entriesPage >= entriesTotalPages) {
      setEntriesPage(entriesTotalPages - 1);
    }
  }, [entriesQuery.data, entriesPage, entriesTotalPages]);

  const handleCreateEntry = useCallback(
    (values: InlineEntryValues) =>
      runAction(
        () =>
          onCreateEntry({
            goalId: goal.id,
            entryDate: values.entryDate,
            actualValue: values.actualValue,
            note: values.note,
            countTowardTarget: values.countTowardTarget,
          }),
        { errorMessage: 'Failed to create entry' }
      ),
    [runAction, onCreateEntry, goal.id]
  );

  const handleUpdateEntry = useCallback(
     (entry: DailyEntry, values: InlineEntryValues) =>
       runAction(
         () =>
           onUpdateEntry(entry.id, {
             goalId: entry.goalId,
             entryDate: values.entryDate,
             actualValue: values.actualValue,
             targetValue: entry.targetValue,
             note: values.note,
             countTowardTarget: values.countTowardTarget,
           }),
         { errorMessage: 'Failed to update entry' }
       ),
     [runAction, onUpdateEntry]
   );

  // Today's daily target equivalent (date-only lookup, so the validTo
  // day itself still counts). Zero while paused or on an off day
  // (WORKWEEK weekend, WEEKEND weekday) — the button is then disabled
  // with an explanation instead of inserting into a zero-denominator day.
  const quickAddAmount = quickAddDailyAmount(goal, today());
  const handleQuickAdd = useCallback(() => {
    const dailyTarget = quickAddDailyAmount(goal, today());
    if (dailyTarget <= 0) return undefined;
    return runAction(
      () =>
        onCreateEntry({
          goalId: goal.id,
          entryDate: todayISO(),
          actualValue: dailyTarget,
          note: null,
        }),
      { errorMessage: 'Failed to create entry' }
    );
  }, [runAction, onCreateEntry, goal]);

  const handleAddTarget = useCallback(
    (input: Parameters<typeof addTarget>[0]) =>
      runAction(() => addTarget(input), {
        errorMessage: 'Failed to add target change',
        successMessage: 'Target change saved',
      }),
    [runAction, addTarget]
  );

  const handleUpdateTarget = useCallback(
    (historyId: number, input: Parameters<typeof addTarget>[0]) =>
      runAction(() => updateTarget({ historyId, input }), {
        errorMessage: 'Failed to update target change',
        successMessage: 'Target change updated',
      }),
    [runAction, updateTarget]
  );

  const handleDeleteTarget = useCallback(
    (historyId: number) =>
      runAction(() => deleteTarget(historyId), {
        errorMessage: 'Failed to delete target change',
        successMessage: 'Target change deleted',
      }),
    [runAction, deleteTarget]
  );

  return (
    <div>
      <GoalStats goal={goal} weeklySummary={weeklySummaryQuery.data} />

      <Suspense
        fallback={
          <div className="card mb-6 p-4 text-sm text-[var(--text-muted)]">Loading chart…</div>
        }
      >
        <GoalProgressChart
          goal={goal}
          range={range}
          onRangeChange={setRange}
          isDarkMode={isDarkMode}
        />
      </Suspense>

      <GoalEntriesTable
         goal={goal}
         entries={entriesQuery.data?.content ?? []}
         page={entriesPage}
         pageSize={entriesPageSize}
         totalPages={entriesQuery.data?.totalPages ?? 1}
         totalElements={entriesQuery.data?.totalElements ?? 0}
         loadError={entriesQuery.isError ? entriesQuery.error : null}
         onRetryLoad={() => void entriesQuery.refetch()}
         onPageChange={setEntriesPage}
         onCreate={handleCreateEntry}
         onUpdate={handleUpdateEntry}
         onDelete={onDeleteEntry}
         onQuickAdd={handleQuickAdd}
         quickAddAmount={quickAddAmount}
         isMutating={isMutatingEntry}
         deletingEntryId={deletingEntryId}
       />

      <GoalTargetHistory
        goal={goal}
        onAdd={handleAddTarget}
        onUpdate={handleUpdateTarget}
        onDelete={handleDeleteTarget}
        isMutating={isAdding || isUpdating || isDeleting}
      />

    </div>
  );
};

export default React.memo(GoalDetail);
