import type { Goal, GoalPriority } from '../types';

/**
 * The one owner of goal-list ordering: HIGH first, then MEDIUM, then
 * LOW; within a level, name (Slovak collation), then id so identical
 * names still order deterministically. The backend returns goals
 * unordered and the active/tag filters only remove rows, so sorting
 * here — after filtering, in GoalsView — orders exactly the visible
 * list without affecting charts or dropdowns. A goal without a
 * priority (older API/cache) counts as MEDIUM, the stored default.
 * Inactive/paused goals sort by the same rule; activity is a filter,
 * not an ordering key.
 */
const PRIORITY_RANK: Record<GoalPriority, number> = {
  HIGH: 0,
  MEDIUM: 1,
  LOW: 2,
};

export function goalPriority(goal: Goal): GoalPriority {
  return goal.priority ?? 'MEDIUM';
}

export function sortGoalsByPriority(goals: Goal[]): Goal[] {
  return [...goals].sort((a, b) => {
    const byPriority = PRIORITY_RANK[goalPriority(a)] - PRIORITY_RANK[goalPriority(b)];
    if (byPriority !== 0) return byPriority;
    const byName = a.name.localeCompare(b.name, 'sk');
    if (byName !== 0) return byName;
    return a.id - b.id;
  });
}
