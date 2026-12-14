import type { Goal } from '../types';
import { sortGoals } from './goalSort';

// Ordering lives in goalSort.ts; this module keeps the priority
// helpers other components already import.
export { goalPriority } from './goalSort';

export function sortGoalsByPriority(goals: Goal[]): Goal[] {
  return sortGoals(goals, 'priority');
}
