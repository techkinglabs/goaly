import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { queryKeys } from '../lib/queryClient';
import { entriesService } from '../services/entriesService';
import type { EntryPageParams } from '../types';
import { addDays, startOfWeek, toLocalISODate, today } from '../utils/date';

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
 * goal stats never need the entry rows themselves.
 */
export function useGoalWeeklySummary(goalId: number) {
  const thisWeekStart = startOfWeek(today());
  const lastWeekStart = addDays(thisWeekStart, -7);
  const weekFrom = toLocalISODate(thisWeekStart);

  return useQuery({
    queryKey: queryKeys.entries.weeklySummary(goalId, weekFrom),
    queryFn: async ({ signal }): Promise<WeeklySummary> => {
      const [thisWeek, lastWeek] = await Promise.all([
        entriesService.summary(goalId, weekFrom, toLocalISODate(today()), signal),
        entriesService.summary(
          goalId,
          toLocalISODate(lastWeekStart),
          toLocalISODate(addDays(thisWeekStart, -1)),
          signal
        ),
      ]);
      return { thisWeek: thisWeek.total, lastWeek: lastWeek.total };
    },
  });
}
