import { describe, expect, it } from 'vitest';
import { formatDay, formatDuration, formatPercent, secondsBetween, uptimeLevel } from './format';

describe('uptimeLevel', () => {
  it.each([
    [null, 'none'],
    [100, 'ok'],
    [99.86, 'ok'], // two failed minutes in a day
    [99.5, 'ok'],
    [99.49, 'partial'],
    [95, 'partial'],
    [94.99, 'major'],
    [0, 'major'],
  ] as const)('%s %% is %s', (uptime, level) => {
    expect(uptimeLevel(uptime)).toBe(level);
  });
});

describe('formatPercent', () => {
  it('follows the locale', () => {
    expect(formatPercent(99.98, 'en')).toBe('99.98%');
    expect(formatPercent(99.98, 'es')).toBe('99,98 %');
  });

  it('keeps at most two decimals and drops trailing zeros', () => {
    expect(formatPercent(100, 'en')).toBe('100%');
    expect(formatPercent(66.666, 'en')).toBe('66.67%');
  });
});

describe('formatDuration', () => {
  it.each([
    [0, '0 s'],
    [45, '45 s'],
    [60, '1 min'],
    [12 * 60 + 30, '12 min'],
    [3 * 3600, '3 h'],
    [3 * 3600 + 5 * 60, '3 h 5 min'],
    [2 * 86400, '2 d'],
    [2 * 86400 + 4 * 3600 + 59, '2 d 4 h'],
    [-5, '0 s'], // clocks a little apart must not show a negative time
  ])('%i s → %s', (seconds, text) => {
    expect(formatDuration(seconds)).toBe(text);
  });
});

describe('dates', () => {
  it('measures seconds between an ISO instant and a date', () => {
    expect(secondsBetween('2026-12-16T10:00:00Z', new Date('2026-12-16T10:24:00Z'))).toBe(1440);
  });

  it('shows a UTC day as that day, whatever the time zone', () => {
    expect(formatDay('2026-12-16', 'en')).toBe('Dec 16, 2026');
    expect(formatDay('2026-01-01', 'es')).toBe('1 ene 2026');
  });
});
