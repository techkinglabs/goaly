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
 *
 * Direction is relative to the mode, not an absolute asc/desc: each
 * mode has a natural default order (Priority = highest first,
 * Name = A–Z, Newest = newest first, Oldest = oldest first) and
 * 'reversed' flips the whole comparator, tie-breakers included.
 * GoalsView resets the direction to 'default' whenever the mode
 * changes, so picking a mode always starts from its natural order;
 * the toggle then reverses that one mode until the next switch.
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

export type GoalSortDirection = 'default' | 'reversed';

export function isGoalSortDirection(value: unknown): value is GoalSortDirection {
  return value === 'default' || value === 'reversed';
}

/** Human wording of an ordering, for the direction toggle's label. */
export const GOAL_SORT_DIRECTION_DESCRIPTIONS: Record<
  GoalSortMode,
  Record<GoalSortDirection, string>
> = {
  priority: { default: 'Highest priority first', reversed: 'Lowest priority first' },
  name: { default: 'Name A–Z', reversed: 'Name Z–A' },
  newest: { default: 'Newest first', reversed: 'Oldest first' },
  oldest: { default: 'Oldest first', reversed: 'Newest first' },
};

export function sortDirectionDescription(
  mode: GoalSortMode,
  direction: GoalSortDirection
): string {
  return GOAL_SORT_DIRECTION_DESCRIPTIONS[mode][direction];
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

function compareGoalsDefault(mode: GoalSortMode): (a: Goal, b: Goal) => number {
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

export function compareGoals(
  mode: GoalSortMode,
  direction: GoalSortDirection = 'default'
): (a: Goal, b: Goal) => number {
  const compare = compareGoalsDefault(mode);
  return direction === 'reversed' ? (a, b) => -compare(a, b) : compare;
}

export function sortGoals(
  goals: Goal[],
  mode: GoalSortMode,
  direction: GoalSortDirection = 'default'
): Goal[] {
  return [...goals].sort(compareGoals(mode, direction));
}
