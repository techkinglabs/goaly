import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useCallback } from 'react';
import { queryKeys } from '../lib/queryClient';
import { activityMappingsService } from '../services/activityMappingsService';
import type { ActivityMappingPayload } from '../types';

/**
 * Activity mappings plus their mutations. Mapping changes create, update or
 * remove generated entries, so entry lists and chart aggregates are
 * invalidated alongside the mapping list itself.
 */
export function useActivityMappings() {
  const queryClient = useQueryClient();

  const query = useQuery({
    queryKey: queryKeys.activityMappings.list(),
    queryFn: ({ signal }) => activityMappingsService.list(signal),
  });

  const invalidate = useCallback(() => {
    void queryClient.invalidateQueries({ queryKey: queryKeys.activityMappings.all });
    void queryClient.invalidateQueries({ queryKey: queryKeys.entries.all });
    void queryClient.invalidateQueries({ queryKey: queryKeys.chart.all });
  }, [queryClient]);

  const createMutation = useMutation({
    mutationFn: (payload: ActivityMappingPayload) => activityMappingsService.create(payload),
    onSuccess: invalidate,
  });

  const updateMutation = useMutation({
    mutationFn: ({ id, payload }: { id: number; payload: ActivityMappingPayload }) =>
      activityMappingsService.update(id, payload),
    onSuccess: invalidate,
  });

  const deleteMutation = useMutation({
    mutationFn: (id: number) => activityMappingsService.remove(id),
    onSuccess: invalidate,
  });

  return {
    mappings: query.data ?? [],
    isLoading: query.isLoading,
    isFetching: query.isFetching,
    error: query.error,
    refetch: query.refetch,

    createMapping: createMutation.mutateAsync,
    updateMapping: updateMutation.mutateAsync,
    deleteMapping: deleteMutation.mutateAsync,

    isCreating: createMutation.isPending,
    isUpdating: updateMutation.isPending,
    isDeleting: deleteMutation.isPending,
    deletingId: deleteMutation.isPending ? deleteMutation.variables : null,
  };
}

export type UseActivityMappingsResult = ReturnType<typeof useActivityMappings>;
