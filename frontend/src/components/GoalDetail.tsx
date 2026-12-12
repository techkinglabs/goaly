import React, { useCallback, useMemo, useState } from 'react';
import type { ChartRange, DailyEntry, DailyEntryPayload, Goal } from '../types';
import { useTargetHistory } from '../hooks/useTargetHistory';
import { useEntryPage, useGoalWeeklySummary } from '../hooks/useEntryPage';
import { useAsyncAction } from '../hooks/useAsyncAction';
import { derivePeriodEquivalents, effectiveHistoryEntry } from '../utils/goalMath';
import { todayISO } from '../utils/date';
import GoalEntriesTable, { type InlineEntryValues } from './goal-detail/GoalEntriesTable';
import GoalProgressChart from './goal-detail/GoalProgressChart';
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
 * Composition root for the goal detail pane.
 *
 * BUGFIX: the previous version returned early (`if (!goal) return …`) *before*
 * calling ~10 `useMemo` hooks, so the hook order changed between renders — a
 * direct violation of the Rules of Hooks that could corrupt state or crash.
 * `goal` is now a required prop and the parent renders the empty state, so
 * every hook here runs unconditionally.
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

  const handleCreateEntry = useCallback(
    (values: InlineEntryValues) =>
      runAction(
        () =>
          onCreateEntry({
            goalId: goal.id,
            entryDate: values.entryDate,
            actualValue: values.actualValue,
            note: values.note,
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
           }),
         { errorMessage: 'Failed to update entry' }
       ),
     [runAction, onUpdateEntry]
   );

   const handleQuickAdd = useCallback(() => {
     const historyEntry = effectiveHistoryEntry(goal, new Date());
     const dailyTarget = derivePeriodEquivalents(
       historyEntry?.targetValue ?? 0,
       historyEntry?.period ?? 'WEEK'
     ).day;
     void onCreateEntry({
       goalId: goal.id,
       entryDate: todayISO(),
       actualValue: dailyTarget,
       note: null,
     });
   }, [onCreateEntry, goal.id]);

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

      <GoalProgressChart
        goal={goal}
        range={range}
        onRangeChange={setRange}
        isDarkMode={isDarkMode}
      />

      <GoalTargetHistory
        goal={goal}
        onAdd={handleAddTarget}
        onUpdate={handleUpdateTarget}
        onDelete={handleDeleteTarget}
        isMutating={isAdding || isUpdating || isDeleting}
      />

       <GoalEntriesTable
         goal={goal}
         entries={entriesQuery.data?.content ?? []}
         page={entriesPage}
         pageSize={entriesPageSize}
         totalPages={entriesQuery.data?.totalPages ?? 1}
         totalElements={entriesQuery.data?.totalElements ?? 0}
         onPageChange={setEntriesPage}
         onCreate={handleCreateEntry}
         onUpdate={handleUpdateEntry}
         onDelete={onDeleteEntry}
         onQuickAdd={handleQuickAdd}
         isMutating={isMutatingEntry}
         deletingEntryId={deletingEntryId}
       />
    </div>
  );
};

export default React.memo(GoalDetail);
