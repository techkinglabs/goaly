import { http } from '../lib/http';
import type { Tag, TagPayload } from '../types';

/** Tag HTTP access. Assigning tags goes through the goal payloads. */
export const tagsService = {
  list(signal?: AbortSignal): Promise<Tag[]> {
    return http.get<Tag[]>('/api/tags', signal);
  },

  create(payload: TagPayload): Promise<Tag> {
    return http.post<Tag>('/api/tags', payload);
  },

  update(id: number, payload: TagPayload): Promise<Tag> {
    return http.put<Tag>(`/api/tags/${id}`, payload);
  },

  remove(id: number): Promise<void> {
    return http.delete<void>(`/api/tags/${id}`);
  },
};
