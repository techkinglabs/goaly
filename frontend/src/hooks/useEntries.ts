import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useCallback, useMemo } from 'react';
import { queryKeys } from '../lib/queryClient';
import { entriesService } from '../services/entriesService';
import type { DailyEntryPayload } from '../types';
import { startOfWeek, toLocalISODate, today } from '../utils/date';

/**
 * Entry mutations plus per-goal totals for the goal list.
 *
 * Entry rows themselves are never loaded wholesale: lists fetch one
 * server-side page via `useEntryPage`, and aggregates come from
 * `/api/entries/totals` and `/api/entries/summary`.
 */
export function useEntries() {
  const queryClient = useQueryClient();
  const weekFrom = toLocalISODate(startOfWeek(today()));

  const totalsQuery = useQuery({
    queryKey: queryKeys.entries.totals(weekFrom),
    queryFn: ({ signal }) => entriesService.totals(weekFrom, signal),
  });

  const invalidate = useCallback(() => {
    void queryClient.invalidateQueries({ queryKey: queryKeys.entries.all });
    // Entry changes shift aggregate chart data too.
    void queryClient.invalidateQueries({ queryKey: queryKeys.chart.all });
  }, [queryClient]);

  const createMutation = useMutation({
    mutationFn: (payload: DailyEntryPayload) => entriesService.create(payload),
    onSuccess: invalidate,
  });

  const updateMutation = useMutation({
    mutationFn: ({ id, payload }: { id: number; payload: DailyEntryPayload }) =>
      entriesService.update(id, payload),
    onSuccess: invalidate,
  });

  const deleteMutation = useMutation({
    mutationFn: (id: number) => entriesService.remove(id),
    onSuccess: invalidate,
  });

  const totalsByGoalId = useMemo(() => {
    const totals = new Map<number, number>();
    for (const row of totalsQuery.data ?? []) totals.set(row.goalId, row.total);
    return totals;
  }, [totalsQuery.data]);

  const weekTotalsByGoalId = useMemo(() => {
    const totals = new Map<number, number>();
    for (const row of totalsQuery.data ?? []) totals.set(row.goalId, row.weekTotal);
    return totals;
  }, [totalsQuery.data]);

  return {
    totalsByGoalId,
    weekTotalsByGoalId,

    isLoading: totalsQuery.isLoading,
    isFetching: totalsQuery.isFetching,
    error: totalsQuery.error,
    refetch: totalsQuery.refetch,

    createEntry: createMutation.mutateAsync,
    updateEntry: updateMutation.mutateAsync,
    deleteEntry: deleteMutation.mutateAsync,

    isCreating: createMutation.isPending,
    isUpdating: updateMutation.isPending,
    isDeleting: deleteMutation.isPending,
    deletingId: deleteMutation.isPending ? deleteMutation.variables : null,
  };
}

export type UseEntriesResult = ReturnType<typeof useEntries>;
