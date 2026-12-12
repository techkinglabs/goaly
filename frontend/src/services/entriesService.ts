import { http } from '../lib/http';
import type {
  DailyEntry,
  DailyEntryPayload,
  EntryPageParams,
  EntryTotals,
  PageResponse,
} from '../types';

/** All daily-entry HTTP access. Lists are always server-paged. */
export const entriesService = {
  page(params: EntryPageParams, signal?: AbortSignal): Promise<PageResponse<DailyEntry>> {
    const query = new URLSearchParams({
      page: String(params.page),
      size: String(params.size),
      sortField: params.sortField,
      sortDirection: params.sortDirection,
    });
    if (params.goalId != null) query.set('goalId', String(params.goalId));
    if (params.dateFrom) query.set('dateFrom', params.dateFrom);
    if (params.dateTo) query.set('dateTo', params.dateTo);
    return http.get<PageResponse<DailyEntry>>(`/api/entries?${query}`, signal);
  },

  totals(weekFrom: string, signal?: AbortSignal): Promise<EntryTotals[]> {
    return http.get<EntryTotals[]>(`/api/entries/totals?weekFrom=${weekFrom}`, signal);
  },

  summary(
    goalId: number,
    from: string,
    to: string,
    signal?: AbortSignal
  ): Promise<{ total: number }> {
    return http.get<{ total: number }>(
      `/api/entries/summary?goalId=${goalId}&from=${from}&to=${to}`,
      signal
    );
  },

  create(payload: DailyEntryPayload): Promise<DailyEntry> {
    return http.post<DailyEntry>('/api/entries', payload);
  },

  update(id: number, payload: DailyEntryPayload): Promise<DailyEntry> {
    return http.put<DailyEntry>(`/api/entries/${id}`, payload);
  },

  remove(id: number): Promise<void> {
    return http.delete<void>(`/api/entries/${id}`);
  },
};
