import { describe, expect, it } from 'vitest';
import { SOURCE_LANGUAGE, placeholders, validateCatalogs } from './validate';
import source from './locales/en.json';

const sourceCatalog = {
  Broker: 'Broker',
  'Current theme: {{theme}}. Switch to {{nextTheme}} mode':
    'Current theme: {{theme}}. Switch to {{nextTheme}} mode'
};

describe('validateCatalogs', () => {
  it('accepts a complete catalog', () => {
    const { errors, warnings } = validateCatalogs(sourceCatalog, {
      xx: { ...sourceCatalog }
    });

    expect(errors).toEqual([]);
    expect(warnings).toEqual([]);
  });

  it('only warns about missing messages, they fall back to the source language', () => {
    const { errors, warnings } = validateCatalogs(sourceCatalog, {
      xx: { Broker: 'Broker [xx]' }
    });

    expect(errors).toEqual([]);
    expect(warnings).toHaveLength(1);
    expect(warnings[0]).toContain('Current theme');
  });

  it('rejects keys that do not exist in the source catalog', () => {
    const { errors } = validateCatalogs(sourceCatalog, {
      xx: { ...sourceCatalog, Removed: 'Removed' }
    });

    expect(errors).toEqual([`xx: "Removed" does not exist in ${SOURCE_LANGUAGE}`]);
  });

  it('rejects placeholders that do not match the source message', () => {
    const { errors } = validateCatalogs(sourceCatalog, {
      xx: {
        Broker: 'Broker',
        'Current theme: {{theme}}. Switch to {{nextTheme}} mode': 'Current theme: {{theme}}'
      }
    });

    expect(errors).toEqual([
      'xx: "Current theme: {{theme}}. Switch to {{nextTheme}} mode" is missing nextTheme'
    ]);
  });

  it('rejects unknown placeholders and empty values', () => {
    const { errors } = validateCatalogs(sourceCatalog, {
      xx: {
        Broker: '',
        'Current theme: {{theme}}. Switch to {{nextTheme}} mode':
          'Theme {{theme}} to {{nextTheme}} {{extra}}'
      }
    });

    expect(errors).toEqual([
      'xx: "Broker" must be a non-empty string',
      'xx: "Current theme: {{theme}}. Switch to {{nextTheme}} mode" has unknown placeholders extra'
    ]);
  });

  it('rejects catalogs that are not JSON objects', () => {
    const { errors, warnings } = validateCatalogs(sourceCatalog, { xx: null });

    expect(errors).toEqual(['xx: catalog must be a JSON object']);
    expect(warnings).toEqual([]);
  });

  it('validates the source catalog itself', () => {
    expect(validateCatalogs({}, {}).errors).toEqual(['en: catalog is empty']);
    expect(validateCatalogs({ Broker: '' }, {}).errors).toEqual([
      'en: "Broker" must be a non-empty string'
    ]);
    expect(validateCatalogs({ Broker: null }, {}).errors).toEqual([
      'en: "Broker" must be a non-empty string'
    ]);
    expect(validateCatalogs(null, {}).errors).toEqual(['en: catalog must be a JSON object']);
  });

  it('rejects a source message that drops a placeholder from its key', () => {
    expect(validateCatalogs({ '{{username}} (Logout)': 'Logout' }, {}).errors).toEqual([
      'en: "{{username}} (Logout)" is missing username'
    ]);
  });

  it('keeps the shipped source catalog valid', () => {
    expect(validateCatalogs(source, {}).errors).toEqual([]);
  });

  it('allows language-specific plural forms', () => {
    const sourceWithPlural = {
      'topic.copy.count_one': '{{count}} topic',
      'topic.copy.count_other': '{{count}} topics'
    };
    const { errors, warnings } = validateCatalogs(sourceWithPlural, {
      xx: {
        'topic.copy.count_one': '{{count}} [xx] one',
        'topic.copy.count_few': '{{count}} [xx] few',
        'topic.copy.count_many': '{{count}} [xx] many',
        'topic.copy.count_other': '{{count}} [xx] other'
      }
    });

    expect(errors).toEqual([]);
    expect(warnings).toEqual([]);
  });
});

describe('placeholders', () => {
  it('reads placeholder names with optional spaces', () => {
    expect([...placeholders('{{count}} of {{ total }}')]).toEqual(['count', 'total']);
  });

  it('reads placeholders with formatting and the unescaped prefix', () => {
    expect([...placeholders('{{extra, number}} {{- skipped}} {{ total }}')]).toEqual([
      'extra',
      'skipped',
      'total'
    ]);
    expect([...placeholders('{{user-name}}')]).toEqual(['user-name']);
  });

  it('rejects unrecognized formatted and hyphenated placeholders', () => {
    const { errors } = validateCatalogs(sourceCatalog, {
      xx: {
        Broker: 'Broker {{extra, number}} {{user-name}}',
        'Current theme: {{theme}}. Switch to {{nextTheme}} mode':
          'Current theme: {{theme}}. Switch to {{nextTheme}} mode'
      }
    });

    expect(errors).toEqual(['xx: "Broker" has unknown placeholders extra, user-name']);
  });
});
