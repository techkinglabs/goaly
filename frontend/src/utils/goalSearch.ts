import type { Goal } from '../types';

/**
 * Wildcard search over goal names, used by the goals list header.
 * It composes with the Active/Inactive/All filter (server-side), the
 * tag OR filter and sorting in GoalsView; it only narrows the list.
 *
 * Matching rules:
 * - Case- and diacritics-insensitive: both the name and the query are
 *   normalized (NFD, combining marks stripped, lowercased), so
 *   "prechadzka" finds "Prechádzka" and vice versa.
 * - No wildcards in the query: substring ("contains") match.
 * - With wildcards it is a glob matched against the whole name:
 *   `*` is any sequence of characters (including none), `?` is
 *   exactly one character. So `java*` matches names starting with
 *   "java", and `*java*` is the explicit "contains" form.
 * - Every other character is literal, including regex specials
 *   like `.` or `+` ("c++*" finds "C++ blocks", not "C blocks").
 * - An empty or whitespace-only query matches everything.
 */
export function normalizeSearchText(value: string): string {
  return value
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase();
}

const REGEX_SPECIALS = /[.+^${}()|[\]\\]/g;

/**
 * Compiles a query into a name predicate once, so filtering a list
 * does not rebuild the pattern for every goal.
 */
export function compileGoalSearch(query: string): (name: string) => boolean {
  const pattern = normalizeSearchText(query.trim());
  if (pattern === '') {
    return () => true;
  }
  if (!pattern.includes('*') && !pattern.includes('?')) {
    return (name) => normalizeSearchText(name).includes(pattern);
  }
  const source = [...pattern]
    .map((char) => {
      if (char === '*') return '.*';
      if (char === '?') return '.';
      return char.replace(REGEX_SPECIALS, '\\$&');
    })
    .join('');
  // Anchored glob; `s` lets `.`/`.*` span any character in a name,
  // `u` makes `?` one code point rather than one UTF-16 unit.
  const regex = new RegExp(`^${source}$`, 'su');
  return (name) => regex.test(normalizeSearchText(name));
}

export function matchesGoalSearch(name: string, query: string): boolean {
  return compileGoalSearch(query)(name);
}

export function filterGoalsBySearch(goals: Goal[], query: string): Goal[] {
  const matches = compileGoalSearch(query);
  return goals.filter((goal) => matches(goal.name));
}
