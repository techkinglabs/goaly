import { describe, expect, it } from 'vitest';
import type { Goal } from '../types';
import { filterGoalsBySearch, matchesGoalSearch, normalizeSearchText } from './goalSearch';

const goal = (id: number, name: string): Goal => ({
  id,
  name,
  unit: 'steps',
  active: true,
});

describe('normalizeSearchText', () => {
  it('lowercases and strips Slovak diacritics', () => {
    expect(normalizeSearchText('Prechádzka ĽŠČŤŽÝÁÍÉ ÔÄŇ')).toBe('prechadzka lsctzyaie oan');
  });
});

describe('matchesGoalSearch without wildcards', () => {
  it('is a case-insensitive substring match', () => {
    expect(matchesGoalSearch('JAVA deep blocks', 'java')).toBe(true);
    expect(matchesGoalSearch('JAVA deep blocks', 'DEEP')).toBe(true);
    expect(matchesGoalSearch('JAVA deep blocks', 'kotlin')).toBe(false);
  });

  it('ignores diacritics in both directions', () => {
    expect(matchesGoalSearch('Prechádzka ráno', 'prechadzka rano')).toBe(true);
    expect(matchesGoalSearch('Prechadzka rano', 'prechádzka')).toBe(true);
  });

  it('matches everything for an empty or whitespace-only query', () => {
    expect(matchesGoalSearch('Anything', '')).toBe(true);
    expect(matchesGoalSearch('Anything', '   ')).toBe(true);
  });

  it('trims the query', () => {
    expect(matchesGoalSearch('Clean Flat', '  clean  ')).toBe(true);
  });
});

describe('matchesGoalSearch with wildcards', () => {
  it('* matches any sequence, anchored to the whole name', () => {
    expect(matchesGoalSearch('Running', 'run*')).toBe(true);
    expect(matchesGoalSearch('Morning run', 'run*')).toBe(false);
    expect(matchesGoalSearch('Morning run', '*run')).toBe(true);
    expect(matchesGoalSearch('Morning run daily', '*run*')).toBe(true);
    expect(matchesGoalSearch('Run', 'run*')).toBe(true); // * may be empty
    expect(matchesGoalSearch('Anything at all', '*')).toBe(true);
  });

  it('? matches exactly one character', () => {
    expect(matchesGoalSearch('Run', 'r?n')).toBe(true);
    expect(matchesGoalSearch('Rn', 'r?n')).toBe(false);
    expect(matchesGoalSearch('Ruun', 'r?n')).toBe(false);
    expect(matchesGoalSearch('Clean Flat', 'clean fla?')).toBe(true);
  });

  it('combines wildcards with case/diacritics insensitivity', () => {
    expect(matchesGoalSearch('Prechádzka ráno', 'prechadzka*')).toBe(true);
    expect(matchesGoalSearch('Čítanie', '?itanie')).toBe(true);
  });

  it('treats regex specials as literal characters', () => {
    expect(matchesGoalSearch('Version 1.5 notes', 'version 1.5*')).toBe(true);
    expect(matchesGoalSearch('Version 125 notes', 'version 1.5*')).toBe(false);
    expect(matchesGoalSearch('C++ blocks', 'c++*')).toBe(true);
    expect(matchesGoalSearch('C blocks', 'c++*')).toBe(false);
    expect(matchesGoalSearch('Read (daily)', 'read (*')).toBe(true);
    expect(matchesGoalSearch('a.c', 'a.c')).toBe(true);
    expect(matchesGoalSearch('abc', 'a.c')).toBe(false);
  });
});

describe('filterGoalsBySearch', () => {
  it('keeps only matching goals and does not mutate the input', () => {
    const goals = [goal(1, 'JAVA deep blocks'), goal(2, 'Clean Flat'), goal(3, 'Java Interview')];
    expect(filterGoalsBySearch(goals, 'java*').map((g) => g.id)).toEqual([1, 3]);
    expect(filterGoalsBySearch(goals, '').map((g) => g.id)).toEqual([1, 2, 3]);
    expect(goals).toHaveLength(3);
  });
});
