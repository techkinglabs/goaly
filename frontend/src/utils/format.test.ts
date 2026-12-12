import { describe, expect, it } from 'vitest';
import { formatNumber, formatPercent } from './format';

describe('formatNumber', () => {
  it('groups thousands and drops the trailing .0', () => {
    expect(formatNumber(32611.0)).toBe('32\u00A0611');
    expect(formatNumber(49000)).toBe('49\u00A0000');
  });

  it('rounds large values to whole numbers', () => {
    expect(formatNumber(213062.5)).toBe('213\u00A0063');
    expect(formatNumber(2556750.0)).toBe('2\u00A0556\u00A0750');
  });

  it('keeps one decimal for small values', () => {
    expect(formatNumber(2.5)).toBe('2,5');
    expect(formatNumber(60)).toBe('60');
    expect(formatNumber(0)).toBe('0');
  });

  it('handles non-finite values', () => {
    expect(formatNumber(Number.NaN)).toBe('—');
    expect(formatNumber(Number.POSITIVE_INFINITY)).toBe('—');
  });
});

describe('formatPercent', () => {
  it('formats with one decimal by default', () => {
    expect(formatPercent(66.6)).toBe('66,6 %');
  });

  it('supports whole percents', () => {
    expect(formatPercent(15, 0)).toBe('15 %');
    expect(formatPercent(188.3)).toBe('188,3 %');
  });
});
