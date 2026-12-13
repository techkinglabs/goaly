import { http } from '../lib/http';
import type { ISODateString } from '../utils/date';
import type { GoalPeriod } from '../types';

export interface TargetHistoryInput {
  goalId: number;
  validFrom: ISODateString;
  validTo?: ISODateString | null;
  targetValue: number;
  period?: GoalPeriod;
  /** Default true: end previous target the day before this one starts. False keeps a pause gap. */
  relinkPrevious?: boolean;
}

/**
 * The backend consumes a JSON request body that mirrors
 * {@code org.techkinglabs.dto.TargetHistoryRequest}
 * ({@code validFrom}, {@code validTo}, {@code targetValue}, {@code period}, {@code relinkPrevious}),
 * so the payload is sent verbatim as the request body.
 */
export const targetHistoryService = {
  add({ goalId, validFrom, validTo, targetValue, period = 'WEEK', relinkPrevious = true }: TargetHistoryInput): Promise<unknown> {
    return http.post<unknown>(`/api/goals/${goalId}/target`, { validFrom, validTo, targetValue, period, relinkPrevious });
  },

  update(
    historyId: number,
    { goalId, validFrom, validTo, targetValue, period = 'WEEK', relinkPrevious = true }: TargetHistoryInput
  ): Promise<unknown> {
    return http.put<unknown>(`/api/goals/${goalId}/target/${historyId}`, { validFrom, validTo, targetValue, period, relinkPrevious });
  },

  remove(goalId: number, historyId: number): Promise<void> {
    return http.delete<void>(`/api/goals/${goalId}/target/${historyId}`);
  },
};
