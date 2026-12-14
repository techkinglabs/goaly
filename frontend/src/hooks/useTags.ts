import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useCallback } from 'react';
import { queryKeys } from '../lib/queryClient';
import { tagsService } from '../services/tagsService';
import type { TagPayload } from '../types';

/**
 * Tags plus their mutations. Renaming, recolouring or deleting a tag
 * changes the chips on goal cards, so goal lists are invalidated too.
 */
export function useTags() {
  const queryClient = useQueryClient();

  const query = useQuery({
    queryKey: queryKeys.tags.list(),
    queryFn: ({ signal }) => tagsService.list(signal),
  });

  const invalidate = useCallback(() => {
    void queryClient.invalidateQueries({ queryKey: queryKeys.tags.all });
    void queryClient.invalidateQueries({ queryKey: queryKeys.goals.all });
  }, [queryClient]);

  const createMutation = useMutation({
    mutationFn: (payload: TagPayload) => tagsService.create(payload),
    onSuccess: invalidate,
  });

  const updateMutation = useMutation({
    mutationFn: ({ id, payload }: { id: number; payload: TagPayload }) =>
      tagsService.update(id, payload),
    onSuccess: invalidate,
  });

  const deleteMutation = useMutation({
    mutationFn: (id: number) => tagsService.remove(id),
    onSuccess: invalidate,
  });

  return {
    tags: query.data ?? [],
    isLoading: query.isLoading,
    error: query.error,
    createTag: createMutation.mutateAsync,
    updateTag: updateMutation.mutateAsync,
    deleteTag: deleteMutation.mutateAsync,
    isMutating:
      createMutation.isPending || updateMutation.isPending || deleteMutation.isPending,
  };
}

export type UseTagsResult = ReturnType<typeof useTags>;
