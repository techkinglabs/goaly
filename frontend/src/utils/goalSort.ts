import type { Goal, GoalPriority } from '../types';

/**
 * The one owner of goal-list ordering. Sorting applies in GoalsView
 * after the Active/Inactive/All and tag OR filters, so it orders
 * exactly the visible list without affecting charts or dropdowns.
 *
 * There is no createdAt on a goal; "created" uses the id as the
 * creation-order proxy. Ids are database IDENTITY values handed out
 * in insert order, so a higher id was created later. (Gaps from
 * rolled-back inserts do not matter, only relative order does.)
 *
 * Selector labels are deliberately neutral (Priority / Name /
 * Created): the direction toggle owns the actual order, so a label
 * never contradicts it. Direction is relative to the mode, not an
 * absolute asc/desc: each mode has a natural default order
 * (Priority = highest first, Name = A–Z, Created = newest first)
 * and 'reversed' flips the whole comparator, tie-breakers included.
 * GoalsView resets the direction to 'default' whenever the mode
 * changes, so picking a mode always starts from its natural order;
 * the toggle then reverses that one mode until the next switch.
 *
 * Every mode ends with a deterministic tie-breaker so equal keys
 * never shuffle between renders. A goal without a priority (older
 * API/cache) counts as MEDIUM, the stored default.
 */
export const GOAL_SORT_MODES = ['priority', 'name', 'created'] as const;

export type GoalSortMode = (typeof GOAL_SORT_MODES)[number];

export const GOAL_SORT_LABELS: Record<GoalSortMode, string> = {
  priority: 'Priority',
  name: 'Name',
  created: 'Created',
};

export function isGoalSortMode(value: unknown): value is GoalSortMode {
  return typeof value === 'string' && (GOAL_SORT_MODES as readonly string[]).includes(value);
}

export type GoalSortDirection = 'default' | 'reversed';

export function isGoalSortDirection(value: unknown): value is GoalSortDirection {
  return value === 'default' || value === 'reversed';
}

export interface GoalSortSelection {
  mode: GoalSortMode;
  direction: GoalSortDirection;
}

/**
 * Resolve persisted sort values, migrating the retired
 * 'newest'/'oldest' modes: they were really the Created mode in its
 * default/reversed direction, so the stored direction is replaced
 * by the one the legacy mode implied. Anything unrecognised falls
 * back to Priority in its natural order.
 */
export function resolveStoredGoalSort(
  storedMode: unknown,
  storedDirection: unknown
): GoalSortSelection {
  if (storedMode === 'newest') return { mode: 'created', direction: 'default' };
  if (storedMode === 'oldest') return { mode: 'created', direction: 'reversed' };
  if (!isGoalSortMode(storedMode)) return { mode: 'priority', direction: 'default' };
  return {
    mode: storedMode,
    direction: isGoalSortDirection(storedDirection) ? storedDirection : 'default',
  };
}

/** Human wording of the actual order, for the direction toggle's label. */
export const GOAL_SORT_DIRECTION_DESCRIPTIONS: Record<
  GoalSortMode,
  Record<GoalSortDirection, string>
> = {
  priority: { default: 'Highest priority first', reversed: 'Lowest priority first' },
  name: { default: 'Name A–Z', reversed: 'Name Z–A' },
  created: { default: 'Newest first', reversed: 'Oldest first' },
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
    case 'created':
      // Newest first; 'reversed' flips this to oldest first.
      return (a, b) => b.id - a.id;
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
