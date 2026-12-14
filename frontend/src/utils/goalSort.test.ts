import { describe, expect, it } from 'vitest';
import type { Goal, GoalPriority } from '../types';
import { isGoalSortMode, sortGoals } from './goalSort';
import { filterGoalsByTags } from './tags';

const goal = (
  id: number,
  name: string,
  priority?: GoalPriority,
  extra: Partial<Goal> = {}
): Goal => ({
  id,
  name,
  unit: 'steps',
  active: true,
  priority,
  ...extra,
});

describe('sortGoals priority mode', () => {
  it('orders HIGH, then MEDIUM, then LOW, by name within a level', () => {
    const goals = [
      goal(1, 'Low one', 'LOW'),
      goal(2, 'Zebra high', 'HIGH'),
      goal(3, 'Medium one', 'MEDIUM'),
      goal(4, 'Apple high', 'HIGH'),
    ];
    expect(sortGoals(goals, 'priority').map((g) => g.id)).toEqual([4, 2, 3, 1]);
  });

  it('treats a missing priority as MEDIUM and breaks name ties by id', () => {
    const goals = [goal(7, 'Run'), goal(3, 'Run'), goal(9, 'Low', 'LOW')];
    expect(sortGoals(goals, 'priority').map((g) => g.id)).toEqual([3, 7, 9]);
  });
});

describe('sortGoals name mode', () => {
  it('sorts A-Z case-insensitively with Slovak collation, ignoring priority', () => {
    const goals = [
      goal(1, 'čerešňa', 'HIGH'),
      goal(2, 'Citrón', 'LOW'),
      goal(3, 'banana', 'LOW'),
      goal(4, 'Apple', 'LOW'),
    ];
    expect(sortGoals(goals, 'name').map((g) => g.name)).toEqual([
      'Apple',
      'banana',
      'Citrón',
      'čerešňa',
    ]);
  });

  it('breaks identical-name ties by id ascending', () => {
    const goals = [goal(7, 'Run', 'HIGH'), goal(3, 'Run', 'LOW')];
    expect(sortGoals(goals, 'name').map((g) => g.id)).toEqual([3, 7]);
  });
});

describe('sortGoals newest/oldest modes', () => {
  // No createdAt exists; id is the creation-order proxy.
  const goals = [goal(5, 'Middle'), goal(9, 'Last created'), goal(2, 'First created')];

  it('newest first is id descending', () => {
    expect(sortGoals(goals, 'newest').map((g) => g.id)).toEqual([9, 5, 2]);
  });

  it('oldest first is id ascending', () => {
    expect(sortGoals(goals, 'oldest').map((g) => g.id)).toEqual([2, 5, 9]);
  });
});

describe('sortGoals general', () => {
  it('does not mutate the input array', () => {
    const goals = [goal(1, 'B', 'LOW'), goal(2, 'A', 'HIGH')];
    sortGoals(goals, 'name');
    expect(goals.map((g) => g.id)).toEqual([1, 2]);
  });

  it('applies after the tag OR filter', () => {
    const goals = [
      goal(1, 'Untagged newest', 'HIGH', { tags: [] }),
      goal(2, 'Tagged older', 'LOW', { tags: [{ id: 10, name: 'Health', color: '#22c55e' }] }),
      goal(3, 'Tagged newer', 'HIGH', { tags: [{ id: 20, name: 'Outdoor', color: '#3b82f6' }] }),
    ];
    const visible = sortGoals(filterGoalsByTags(goals, [10, 20]), 'newest');
    expect(visible.map((g) => g.id)).toEqual([3, 2]);
  });
});

describe('isGoalSortMode', () => {
  it('accepts the four modes and rejects anything else (stale localStorage)', () => {
    expect(isGoalSortMode('priority')).toBe(true);
    expect(isGoalSortMode('name')).toBe(true);
    expect(isGoalSortMode('newest')).toBe(true);
    expect(isGoalSortMode('oldest')).toBe(true);
    expect(isGoalSortMode('createdAt')).toBe(false);
    expect(isGoalSortMode(null)).toBe(false);
    expect(isGoalSortMode(42)).toBe(false);
  });
});
