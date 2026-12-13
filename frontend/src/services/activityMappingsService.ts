import { http } from '../lib/http';
import type { ActivityMapping, ActivityMappingPayload } from '../types';

/** Activity-mapping (conversion rule) HTTP access. */
export const activityMappingsService = {
  list(signal?: AbortSignal): Promise<ActivityMapping[]> {
    return http.get<ActivityMapping[]>('/api/activity-mappings', signal);
  },

  create(payload: ActivityMappingPayload): Promise<ActivityMapping> {
    return http.post<ActivityMapping>('/api/activity-mappings', payload);
  },

  update(id: number, payload: ActivityMappingPayload): Promise<ActivityMapping> {
    return http.put<ActivityMapping>(`/api/activity-mappings/${id}`, payload);
  },

  remove(id: number): Promise<void> {
    return http.delete<void>(`/api/activity-mappings/${id}`);
  },
};
