import { describe, expect, it } from 'vitest';
import type { Goal } from '../types';
import { filterGoalsByTags, toggleTagSelection } from './tags';

const goal = (id: number, tagIds: number[]): Goal => ({
  id,
  name: `Goal ${id}`,
  unit: 'steps',
  active: true,
  tags: tagIds.map((tagId) => ({ id: tagId, name: `Tag ${tagId}`, color: '#22c55e' })),
});

describe('filterGoalsByTags', () => {
  const goals = [goal(1, [10, 20]), goal(2, [20]), goal(3, []), { ...goal(4, []), tags: undefined }];

  it('shows everything with no selection', () => {
    expect(filterGoalsByTags(goals, [])).toHaveLength(4);
  });

  it('matches a goal carrying the selected tag among several', () => {
    expect(filterGoalsByTags(goals, [10]).map((g) => g.id)).toEqual([1]);
  });

  it('uses OR across selected tags', () => {
    expect(filterGoalsByTags(goals, [10, 20]).map((g) => g.id)).toEqual([1, 2]);
  });

  it('hides untagged goals while filtering', () => {
    expect(filterGoalsByTags(goals, [99])).toEqual([]);
  });
});

describe('toggleTagSelection', () => {
  it('adds and removes', () => {
    expect(toggleTagSelection([], 1)).toEqual([1]);
    expect(toggleTagSelection([1, 2], 1)).toEqual([2]);
  });
});
