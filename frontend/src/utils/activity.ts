import type { ActivityMapping } from '../types';

/** The enabled mapping counting entries of `goalId` toward another goal, if any. */
export function enabledMappingForGoal(
  mappings: ActivityMapping[],
  goalId: number
): ActivityMapping | undefined {
  return mappings.find((mapping) => mapping.enabled && mapping.sourceGoalId === goalId);
}

/**
 * Converted target-goal value for an entry under a mapping: the entry value
 * (in the source goal's unit) times the coefficient. Null when no value yet.
 */
export function convertedValue(
  mapping: ActivityMapping,
  actualValue: number | null | undefined
): number | null {
  if (actualValue == null || !Number.isFinite(actualValue)) return null;
  return actualValue * mapping.coefficient;
}
