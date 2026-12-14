import type { Goal } from '../types';

/** Preset tag colours; the backend accepts any #rrggbb value. */
export const TAG_COLORS = [
  '#22c55e',
  '#3b82f6',
  '#a855f7',
  '#f59e0b',
  '#ef4444',
  '#14b8a6',
  '#ec4899',
  '#64748b',
] as const;

/**
 * Tag filter is OR: with several tags selected a goal shows when it
 * carries at least one of them. No selection shows everything.
 */
export function filterGoalsByTags(goals: Goal[], selectedTagIds: number[]): Goal[] {
  if (selectedTagIds.length === 0) return goals;
  const selected = new Set(selectedTagIds);
  return goals.filter((goal) => (goal.tags ?? []).some((tag) => selected.has(tag.id)));
}

export function toggleTagSelection(selectedTagIds: number[], tagId: number): number[] {
  return selectedTagIds.includes(tagId)
    ? selectedTagIds.filter((id) => id !== tagId)
    : [...selectedTagIds, tagId];
}
