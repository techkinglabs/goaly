import { describe, expect, it } from 'vitest';
import { weekendAreas, weekendFill } from './weekendShading';

// 2026-12-14 is a Monday, so 2026-12-19/20 are Sat/Sun.
const week = [
  '2026-12-14',
  '2026-12-15',
  '2026-12-16',
  '2026-12-17',
  '2026-12-18',
  '2026-12-19',
  '2026-12-20',
];

describe('weekendAreas', () => {
  it('merges Saturday and Sunday into one full-day band', () => {
    expect(weekendAreas(week)).toEqual([
      { x1: 4.5, x2: 6.5, startLabel: '2026-12-19' },
    ]);
  });

  it('shades a lone weekend day at the window edge', () => {
    // Sunday 2026-12-20 .. Tuesday 2026-12-22.
    expect(weekendAreas(['2026-12-20', '2026-12-21', '2026-12-22'])).toEqual([
      { x1: -0.5, x2: 0.5, startLabel: '2026-12-20' },
    ]);
    // Friday .. Saturday.
    expect(weekendAreas(['2026-12-18', '2026-12-19'])).toEqual([
      { x1: 0.5, x2: 1.5, startLabel: '2026-12-19' },
    ]);
  });

  it('merges across a month boundary', () => {
    // 2026-01-31 is a Saturday, 2026-02-01 a Sunday.
    const labels = ['2026-01-30', '2026-01-31', '2026-02-01', '2026-02-02'];
    expect(weekendAreas(labels)).toEqual([
      { x1: 0.5, x2: 2.5, startLabel: '2026-01-31' },
    ]);
  });

  it('returns separate bands for separate weekends in a 30-day window', () => {
    const labels = Array.from({ length: 30 }, (_, i) => {
      const d = new Date(2026, 11, 1 + i);
      const m = String(d.getMonth() + 1).padStart(2, '0');
      const day = String(d.getDate()).padStart(2, '0');
      return `${d.getFullYear()}-${m}-${day}`;
    });
    const areas = weekendAreas(labels);
    // Dec 2026 weekends within Dec 1..30: 5-6, 12-13, 19-20, 26-27.
    expect(areas.map((a) => a.startLabel)).toEqual([
      '2026-12-05',
      '2026-12-12',
      '2026-12-19',
      '2026-12-26',
    ]);
  });

  it('does not shade windows longer than 30 days', () => {
    const labels = Array.from({ length: 31 }, (_, i) => {
      const d = new Date(2026, 11, 1 + i);
      const m = String(d.getMonth() + 1).padStart(2, '0');
      const day = String(d.getDate()).padStart(2, '0');
      return `${d.getFullYear()}-${m}-${day}`;
    });
    expect(weekendAreas(labels)).toEqual([]);
  });

  it('does not shade a sparse series spanning more than 30 days', () => {
    expect(weekendAreas(['2026-12-19', '2027-02-20'])).toEqual([]);
  });

  it('handles empty and invalid input', () => {
    expect(weekendAreas([])).toEqual([]);
    expect(weekendAreas(['not-a-date'])).toEqual([]);
    expect(weekendAreas(['2026-12-14', '2026-12-15'])).toEqual([]);
  });
});

describe('weekendFill', () => {
  it('is subtle in both themes', () => {
    expect(weekendFill(true).fillOpacity).toBeLessThanOrEqual(0.04);
    expect(weekendFill(false).fillOpacity).toBeLessThanOrEqual(0.05);
  });
});
