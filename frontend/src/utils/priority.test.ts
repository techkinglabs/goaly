import { describe, expect, it } from 'vitest';
import type { Goal, GoalPriority } from '../types';
import { PRIORITY_FILLED_BARS, sortGoalsByPriority } from './priority';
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

describe('sortGoalsByPriority', () => {
  it('orders HIGH, then MEDIUM, then LOW', () => {
    const goals = [
      goal(1, 'Low one', 'LOW'),
      goal(2, 'High one', 'HIGH'),
      goal(3, 'Medium one', 'MEDIUM'),
    ];
    expect(sortGoalsByPriority(goals).map((g) => g.id)).toEqual([2, 3, 1]);
  });

  it('sorts by name within a level, deterministically when all share a priority', () => {
    const goals = [
      goal(1, 'Walking', 'MEDIUM'),
      goal(2, 'Cleaning', 'MEDIUM'),
      goal(3, 'Sleep', 'MEDIUM'),
    ];
    expect(sortGoalsByPriority(goals).map((g) => g.name)).toEqual([
      'Cleaning',
      'Sleep',
      'Walking',
    ]);
  });

  it('breaks identical-name ties by id', () => {
    const goals = [goal(7, 'Run', 'HIGH'), goal(3, 'Run', 'HIGH')];
    expect(sortGoalsByPriority(goals).map((g) => g.id)).toEqual([3, 7]);
  });

  it('treats a missing priority as MEDIUM', () => {
    const goals = [goal(1, 'No priority'), goal(2, 'Low', 'LOW'), goal(3, 'High', 'HIGH')];
    expect(sortGoalsByPriority(goals).map((g) => g.id)).toEqual([3, 1, 2]);
  });

  it('does not mutate the input array', () => {
    const goals = [goal(1, 'B', 'LOW'), goal(2, 'A', 'HIGH')];
    sortGoalsByPriority(goals);
    expect(goals.map((g) => g.id)).toEqual([1, 2]);
  });

  it('applies within the tag-filtered list (OR filter preserved)', () => {
    const goals = [
      goal(1, 'Untagged high', 'HIGH', { tags: [] }),
      goal(2, 'Tagged low', 'LOW', { tags: [{ id: 10, name: 'Health', color: '#22c55e' }] }),
      goal(3, 'Tagged high', 'HIGH', { tags: [{ id: 20, name: 'Outdoor', color: '#3b82f6' }] }),
    ];
    const visible = sortGoalsByPriority(filterGoalsByTags(goals, [10, 20]));
    expect(visible.map((g) => g.id)).toEqual([3, 2]);
  });

  it('sorts inactive/paused goals by the same rule', () => {
    const goals = [
      goal(1, 'Active low', 'LOW', { active: true }),
      goal(2, 'Paused high', 'HIGH', { active: false, manualActive: true }),
      goal(3, 'Archived medium', 'MEDIUM', { active: false, manualActive: false }),
    ];
    expect(sortGoalsByPriority(goals).map((g) => g.id)).toEqual([2, 3, 1]);
  });
});

describe('PRIORITY_FILLED_BARS', () => {
  it('fills one bar for LOW, two for MEDIUM, three for HIGH', () => {
    expect(PRIORITY_FILLED_BARS).toEqual({ LOW: 1, MEDIUM: 2, HIGH: 3 });
  });
});
