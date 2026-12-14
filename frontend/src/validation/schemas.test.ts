import { describe, expect, it } from 'vitest';
import {
  goalFormSchema,
  hasAtMostDecimalPlaces,
  targetHistorySchema,
  validate,
  type GoalFormValues,
} from './schemas';

const goalValues = (targetValue: string): GoalFormValues => ({
  name: 'Walking',
  unit: 'steps',
  customUnit: '',
  isCustomUnit: false,
  active: true,
  description: '',
  priority: 'MEDIUM',
  targetValue,
  period: 'WORKWEEK',
});

describe('hasAtMostDecimalPlaces', () => {
  it('accepts up to 2 decimal places, including semantic trailing zeros', () => {
    for (const value of ['5', '5.2', '5.25', '5.250', '5.2500', '0.10', '.5', '5.']) {
      expect(hasAtMostDecimalPlaces(value, 2), value).toBe(true);
    }
  });

  it('rejects more than 2 significant decimal places', () => {
    for (const value of ['5.251', '0.001', '1.234', '5.2501']) {
      expect(hasAtMostDecimalPlaces(value, 2), value).toBe(false);
    }
  });

  it('honours exponent notation semantically', () => {
    expect(hasAtMostDecimalPlaces('1.234e2', 2)).toBe(true); // 123.4
    expect(hasAtMostDecimalPlaces('1000e-3', 2)).toBe(true); // 1
    expect(hasAtMostDecimalPlaces('123e-2', 2)).toBe(true); // 1.23
    expect(hasAtMostDecimalPlaces('1234e-3', 2)).toBe(false); // 1.234
  });
});

describe('goalFormSchema target decimal places', () => {
  it('accepts an initial target with at most 2 decimal places', () => {
    const result = validate(goalFormSchema('create'), goalValues('2.500'));
    expect(result.success).toBe(true);
    if (result.success) expect(result.data.initialTargetValue).toBe(2.5);
  });

  it('rejects an initial target with more than 2 decimal places', () => {
    const result = validate(goalFormSchema('create'), goalValues('2.505'));
    expect(result.success).toBe(false);
    if (!result.success) {
      expect(result.fieldErrors.targetValue).toMatch(/at most 2 decimal places/);
    }
  });
});

describe('targetHistorySchema', () => {
  const base = {
    validFrom: '2026-12-14',
    validTo: '',
    targetValue: '500',
    relinkPrevious: true,
  };

  it('accepts WORKWEEK and WEEKEND periods', () => {
    for (const period of ['WORKWEEK', 'WEEKEND'] as const) {
      const result = validate(targetHistorySchema, { ...base, period });
      expect(result.success, period).toBe(true);
      if (result.success) expect(result.data.period).toBe(period);
    }
  });

  it('rejects a target value with more than 2 decimal places', () => {
    const result = validate(targetHistorySchema, {
      ...base,
      period: 'WEEK',
      targetValue: '10.999',
    });
    expect(result.success).toBe(false);
    if (!result.success) {
      expect(result.fieldErrors.targetValue).toMatch(/at most 2 decimal places/);
    }
  });

  it('accepts trailing zeros beyond 2 decimal places', () => {
    const result = validate(targetHistorySchema, {
      ...base,
      period: 'WEEKEND',
      targetValue: '10.9900',
    });
    expect(result.success).toBe(true);
    if (result.success) expect(result.data.targetValue).toBe(10.99);
  });
});
