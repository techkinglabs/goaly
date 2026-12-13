import { describe, expect, it } from 'vitest';
import type { ActivityMapping } from '../types';
import { conversionPreview, convertedValue, enabledMappingForGoal } from './activity';

const mapping = (overrides: Partial<ActivityMapping> = {}): ActivityMapping => ({
  id: 1,
  sourceGoalId: 2,
  targetGoalId: 3,
  coefficient: 20,
  validFrom: '2026-12-13',
  enabled: true,
  ...overrides,
});

describe('enabledMappingForGoal', () => {
  it('finds the enabled mapping for a source goal', () => {
    expect(enabledMappingForGoal([mapping()], 2)?.id).toBe(1);
    expect(enabledMappingForGoal([mapping()], 3)).toBeUndefined();
  });

  it('ignores disabled mappings', () => {
    expect(enabledMappingForGoal([mapping({ enabled: false })], 2)).toBeUndefined();
  });
});

describe('convertedValue', () => {
  it('converts the entry value with the coefficient', () => {
    expect(convertedValue(mapping(), 300)).toBe(6000);
    expect(convertedValue(mapping({ coefficient: 2 }), 5)).toBe(10);
  });

  it('returns null when there is no value yet', () => {
    expect(convertedValue(mapping(), null)).toBeNull();
    expect(convertedValue(mapping(), undefined)).toBeNull();
  });
});

describe('conversionPreview', () => {
  it('shows the converted value when counting toward the target', () => {
    expect(conversionPreview(mapping(), '300', true)).toBe(6000);
  });

  it('hides the preview when the entry opted out', () => {
    expect(conversionPreview(mapping(), '300', false)).toBeNull();
  });

  it('hides the preview without a mapping or a value', () => {
    expect(conversionPreview(undefined, '300', true)).toBeNull();
    expect(conversionPreview(mapping(), '', true)).toBeNull();
    expect(conversionPreview(mapping(), '  ', true)).toBeNull();
    expect(conversionPreview(mapping(), 'abc', true)).toBeNull();
  });
});
