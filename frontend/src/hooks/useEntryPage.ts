import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { queryKeys } from '../lib/queryClient';
import { entriesService } from '../services/entriesService';
import type { EntryPageParams } from '../types';
import { weeklyComparisonRange } from '../utils/goalMath';

/**
 * One server-side page of entries. Only the visible page is fetched;
 * filtering, sorting and paging happen in the database.
 */
export function useEntryPage(params: EntryPageParams) {
  return useQuery({
    queryKey: queryKeys.entries.page(params),
    queryFn: ({ signal }) => entriesService.page(params, signal),
    placeholderData: keepPreviousData,
  });
}

export interface WeeklySummary {
  thisWeek: number;
  lastWeek: number;
}

/**
 * This-week and last-week sums for one goal, aggregated by the server —
 * goal stats never need the entry rows themselves. Last week runs
 * Monday..the same weekday last week (not the full week), matching the
 * partial current week.
 */
export function useGoalWeeklySummary(goalId: number) {
  const range = weeklyComparisonRange();

  return useQuery({
    queryKey: queryKeys.entries.weeklySummary(goalId, range.thisWeekFrom, range.thisWeekTo),
    queryFn: async ({ signal }): Promise<WeeklySummary> => {
      const [thisWeek, lastWeek] = await Promise.all([
        entriesService.summary(goalId, range.thisWeekFrom, range.thisWeekTo, signal),
        entriesService.summary(goalId, range.lastWeekFrom, range.lastWeekTo, signal),
      ]);
      return { thisWeek: thisWeek.total, lastWeek: lastWeek.total };
    },
  });
}
