import { describe, it, expect } from 'vitest';
import { sumDailyEquivalents } from './goalMath';
import { parseLocalDate } from './date';
import type { Goal, GoalPeriod, TargetHistoryEntry } from '../types';
// The denominator rule exists twice: here (goalMath.ts) and in the
// backend ChartDataService. Both sides assert the same shared fixture
// so the copies cannot drift silently. Vitest runs from frontend/,
// hence the path up to the repo-root shared/ directory.
// Read via fs, not a module import: the Docker build context is
// frontend/ only, so tsc in the image cannot resolve ../shared.
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
const fixture = JSON.parse(
  readFileSync(resolve(process.cwd(), '../shared/window-target-parity.json'), 'utf8'),
);

interface ParitySegment {
  validFrom: string;
  validTo: string | null;
  value: number;
  period: GoalPeriod;
}

interface ParityCase {
  name: string;
  history: ParitySegment[];
  window: { from: string; to: string };
  expectedWindowTarget: number;
}

const cases = (fixture as { cases: ParityCase[] }).cases;

describe('window-target denominator parity with backend', () => {
  it('fixture contains cases', () => {
    expect(cases.length).toBeGreaterThan(0);
  });

  it.each(cases.map((c) => [c.name, c] as const))(
    '%s',
    (_name, parityCase) => {
      const goal: Goal = {
        id: 1,
        name: parityCase.name,
        unit: 'steps',
        active: true,
        targetHistory: parityCase.history.map(
          (segment, index): TargetHistoryEntry => ({
            id: index + 1,
            goalId: 1,
            validFrom: segment.validFrom,
            validTo: segment.validTo,
            targetValue: segment.value,
            period: segment.period,
          })
        ),
      };
      const actual = sumDailyEquivalents(
        goal,
        parseLocalDate(parityCase.window.from),
        parseLocalDate(parityCase.window.to)
      );
      expect(actual).toBeCloseTo(parityCase.expectedWindowTarget, 6);
    }
  );
});
