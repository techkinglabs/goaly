import { describe, expect, it } from 'vitest';
import type { Goal, GoalPriority } from '../types';
import {
  isGoalSortDirection,
  isGoalSortMode,
  sortDirectionDescription,
  sortGoals,
} from './goalSort';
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

describe('sortGoals direction', () => {
  const goals = [
    goal(1, 'Low one', 'LOW'),
    goal(2, 'Zebra high', 'HIGH'),
    goal(3, 'Medium one', 'MEDIUM'),
    goal(4, 'Apple high', 'HIGH'),
  ];

  it('explicit default direction is the natural order of the mode', () => {
    expect(sortGoals(goals, 'priority', 'default').map((g) => g.id)).toEqual([4, 2, 3, 1]);
    expect(sortGoals(goals, 'priority')).toEqual(sortGoals(goals, 'priority', 'default'));
  });

  it('reversed priority puts LOW first and names Z-A within a level', () => {
    expect(sortGoals(goals, 'priority', 'reversed').map((g) => g.id)).toEqual([1, 3, 2, 4]);
  });

  it('reversed name sorts Z-A', () => {
    expect(sortGoals(goals, 'name', 'reversed').map((g) => g.name)).toEqual([
      'Zebra high',
      'Medium one',
      'Low one',
      'Apple high',
    ]);
  });

  it('reversed newest is oldest first, reversed oldest is newest first', () => {
    expect(sortGoals(goals, 'newest', 'reversed').map((g) => g.id)).toEqual([1, 2, 3, 4]);
    expect(sortGoals(goals, 'oldest', 'reversed').map((g) => g.id)).toEqual([4, 3, 2, 1]);
  });
});

describe('isGoalSortDirection / sortDirectionDescription', () => {
  it('accepts only default/reversed (stale localStorage falls back)', () => {
    expect(isGoalSortDirection('default')).toBe(true);
    expect(isGoalSortDirection('reversed')).toBe(true);
    expect(isGoalSortDirection('asc')).toBe(false);
    expect(isGoalSortDirection(null)).toBe(false);
  });

  it('words each mode/direction for the toggle label', () => {
    expect(sortDirectionDescription('priority', 'default')).toBe('Highest priority first');
    expect(sortDirectionDescription('priority', 'reversed')).toBe('Lowest priority first');
    expect(sortDirectionDescription('name', 'reversed')).toBe('Name Z–A');
    expect(sortDirectionDescription('newest', 'reversed')).toBe('Oldest first');
  });
});
