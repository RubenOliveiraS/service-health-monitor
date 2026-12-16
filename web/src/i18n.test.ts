import { describe, expect, it } from 'vitest';
import { formattingLocale, messages, pickLocale } from './i18n';

describe('pickLocale', () => {
  it('takes the first language the page speaks', () => {
    expect(pickLocale(['es-ES', 'en'])).toBe('es');
    expect(pickLocale(['gl-ES', 'es-ES'])).toBe('es');
    expect(pickLocale(['EN-gb'])).toBe('en');
  });

  it('falls back to English', () => {
    expect(pickLocale(['fr-FR', 'de'])).toBe('en');
    expect(pickLocale([])).toBe('en');
  });
});

describe('formattingLocale', () => {
  it("keeps the browser's variant of the chosen language", () => {
    expect(formattingLocale(['gl-ES', 'en-GB', 'es-MX'], 'en')).toBe('en-GB');
    expect(formattingLocale(['fr-FR'], 'en')).toBe('en');
  });
});

describe('messages', () => {
  it('has every text in both languages', () => {
    const keys = (locale: 'en' | 'es') => Object.keys(messages(locale)).sort();
    expect(keys('es')).toEqual(keys('en'));
  });
});
