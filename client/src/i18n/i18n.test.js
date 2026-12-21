import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import i18next, {
  DEFAULT_LANGUAGE,
  LANGUAGE_STORAGE_KEY,
  changeLanguage,
  getLanguage,
  registerLocale,
  resolveLanguage
} from './index';

const FIXTURE_LANGUAGE = 'xx';
const fixtureCatalog = {
  Broker: 'Broker [xx]',
  'Current theme: {{theme}}. Switch to {{nextTheme}} mode': 'Theme [xx]: {{theme}} → {{nextTheme}}'
};

describe('i18n', () => {
  beforeEach(async () => {
    window.localStorage.clear();
    registerLocale(FIXTURE_LANGUAGE, fixtureCatalog);
    await changeLanguage(DEFAULT_LANGUAGE);
    window.localStorage.clear();
  });

  afterEach(async () => {
    await changeLanguage(DEFAULT_LANGUAGE);
    window.localStorage.clear();
    document.documentElement.lang = DEFAULT_LANGUAGE;
  });

  it('falls back to the source language for an unknown stored language', () => {
    expect(resolveLanguage(null)).toBe(DEFAULT_LANGUAGE);
    expect(resolveLanguage('unknown')).toBe(DEFAULT_LANGUAGE);
    expect(resolveLanguage(DEFAULT_LANGUAGE)).toBe(DEFAULT_LANGUAGE);
    expect(resolveLanguage('toString')).toBe(DEFAULT_LANGUAGE);
    expect(resolveLanguage('constructor')).toBe(DEFAULT_LANGUAGE);
    expect(resolveLanguage('__proto__')).toBe(DEFAULT_LANGUAGE);
  });

  it('ignores prototype keys as a language', async () => {
    await changeLanguage('toString');

    expect(getLanguage()).toBe(DEFAULT_LANGUAGE);
    expect(window.localStorage.getItem(LANGUAGE_STORAGE_KEY)).toBeNull();
  });

  it('switches language, remembers the choice and updates the document language', async () => {
    await changeLanguage(FIXTURE_LANGUAGE);

    expect(getLanguage()).toBe(FIXTURE_LANGUAGE);
    expect(window.localStorage.getItem(LANGUAGE_STORAGE_KEY)).toBe(FIXTURE_LANGUAGE);
    expect(document.documentElement.lang).toBe(FIXTURE_LANGUAGE);
  });

  it('ignores a language without a catalog', async () => {
    await changeLanguage('unknown');

    expect(getLanguage()).toBe(DEFAULT_LANGUAGE);
    expect(window.localStorage.getItem(LANGUAGE_STORAGE_KEY)).toBeNull();
  });

  it('shows the source text for messages missing from a catalog', async () => {
    await changeLanguage(FIXTURE_LANGUAGE);

    expect(i18next.t('Broker')).toBe('Broker [xx]');
    expect(i18next.t('Nodes')).toBe('Nodes');
  });

  it('interpolates values', async () => {
    await changeLanguage(FIXTURE_LANGUAGE);

    expect(
      i18next.t('Current theme: {{theme}}. Switch to {{nextTheme}} mode', {
        theme: 'dark',
        nextTheme: 'light'
      })
    ).toBe('Theme [xx]: dark → light');
  });

  it('restores a stored locale registered at runtime', async () => {
    await i18next.changeLanguage(DEFAULT_LANGUAGE);
    window.localStorage.setItem(LANGUAGE_STORAGE_KEY, 'yy');
    registerLocale('yy', { Broker: 'Broker [yy]' });
    await new Promise(resolve => setTimeout(resolve, 0));

    expect(getLanguage()).toBe('yy');
    expect(document.documentElement.lang).toBe('yy');
  });
});
