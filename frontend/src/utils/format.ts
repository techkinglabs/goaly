/**
 * Display formatting for numbers.
 *
 * Raw values from the API (32611.0, 213062.5, 2556750.0) must never reach
 * the screen as-is: thousands are grouped with a space, a trailing ".0"
 * is dropped, and large values are rounded to whole numbers because the
 * decimal part carries no information at that magnitude.
 *
 * Slovak grouping is used deliberately — the UI labels are English, but
 * the only user reads numbers the Slovak way (32 611, 66,6 %).
 */
const grouped = new Intl.NumberFormat('sk-SK', {
  minimumFractionDigits: 0,
  maximumFractionDigits: 1,
});

const groupedWhole = new Intl.NumberFormat('sk-SK', {
  minimumFractionDigits: 0,
  maximumFractionDigits: 0,
});

export function formatNumber(value: number): string {
  if (!Number.isFinite(value)) return '—';
  return Math.abs(value) >= 1000 ? groupedWhole.format(value) : grouped.format(value);
}

export function formatPercent(value: number, fractionDigits = 1): string {
  if (!Number.isFinite(value)) return '—';
  const formatter = new Intl.NumberFormat('sk-SK', {
    minimumFractionDigits: fractionDigits,
    maximumFractionDigits: fractionDigits,
  });
  return `${formatter.format(value)} %`;
}
