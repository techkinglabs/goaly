import type { Goal, GoalPriority } from '../types';
import { sortGoals } from './goalSort';

// Ordering lives in goalSort.ts; this module keeps the priority
// helpers other components already import.
export { goalPriority } from './goalSort';

export function sortGoalsByPriority(goals: Goal[]): Goal[] {
  return sortGoals(goals, 'priority');
}

/** Filled bars (of three) for the signal-style priority indicator. */
export const PRIORITY_FILLED_BARS: Record<GoalPriority, number> = {
  LOW: 1,
  MEDIUM: 2,
  HIGH: 3,
};
