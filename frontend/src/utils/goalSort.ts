import type { Goal, GoalPriority } from '../types';

/**
 * The one owner of goal-list ordering. Sorting applies in GoalsView
 * after the Active/Inactive/All and tag OR filters, so it orders
 * exactly the visible list without affecting charts or dropdowns.
 *
 * There is no createdAt on a goal; "newest"/"oldest" use the id as
 * the creation-order proxy. Ids are database IDENTITY values handed
 * out in insert order, so a higher id was created later. (Gaps from
 * rolled-back inserts do not matter, only relative order does.)
 *
 * Every mode ends with a deterministic tie-breaker so equal keys
 * never shuffle between renders. A goal without a priority (older
 * API/cache) counts as MEDIUM, the stored default.
 */
export const GOAL_SORT_MODES = ['priority', 'name', 'newest', 'oldest'] as const;

export type GoalSortMode = (typeof GOAL_SORT_MODES)[number];

export const GOAL_SORT_LABELS: Record<GoalSortMode, string> = {
  priority: 'Priority',
  name: 'Name A–Z',
  newest: 'Newest first',
  oldest: 'Oldest first',
};

export function isGoalSortMode(value: unknown): value is GoalSortMode {
  return typeof value === 'string' && (GOAL_SORT_MODES as readonly string[]).includes(value);
}

const PRIORITY_RANK: Record<GoalPriority, number> = {
  HIGH: 0,
  MEDIUM: 1,
  LOW: 2,
};

export function goalPriority(goal: Goal): GoalPriority {
  return goal.priority ?? 'MEDIUM';
}

// Slovak collation, case-insensitive at the primary level.
const byName = (a: Goal, b: Goal): number => a.name.localeCompare(b.name, 'sk');
const byIdAsc = (a: Goal, b: Goal): number => a.id - b.id;

export function compareGoals(mode: GoalSortMode): (a: Goal, b: Goal) => number {
  switch (mode) {
    case 'name':
      return (a, b) => byName(a, b) || byIdAsc(a, b);
    case 'newest':
      return (a, b) => b.id - a.id;
    case 'oldest':
      return byIdAsc;
    case 'priority':
    default:
      return (a, b) =>
        PRIORITY_RANK[goalPriority(a)] - PRIORITY_RANK[goalPriority(b)] ||
        byName(a, b) ||
        byIdAsc(a, b);
  }
}

export function sortGoals(goals: Goal[], mode: GoalSortMode): Goal[] {
  return [...goals].sort(compareGoals(mode));
}
