export const SOURCE_LANGUAGE = 'en';

const PLACEHOLDER = /\{\{\s*-?\s*([\w.-]+)(?:\s*,[^}]*)?\s*\}\}/g;
const PLURAL_SUFFIX = /_(zero|one|two|few|many|other)$/;

export const placeholders = message => {
  const found = new Set();
  for (const match of String(message).matchAll(PLACEHOLDER)) found.add(match[1]);
  return found;
};

const pluralBase = key => {
  const match = PLURAL_SUFFIX.exec(key);
  return match ? key.slice(0, match.index) : null;
};

/**
 * Checks locale catalogs against the source catalog.
 *
 * A catalog does not have to be complete: a missing message simply falls back to the source
 * language. Broken catalogs are errors: a key that does not exist in the source, a value that is
 * not a string, or interpolation placeholders that do not match the source message.
 */
const isCatalog = value => typeof value === 'object' && value !== null && !Array.isArray(value);

export const validateCatalogs = (source, catalogs = {}) => {
  const errors = [];
  const warnings = [];

  if (!isCatalog(source)) {
    return { errors: [`${SOURCE_LANGUAGE}: catalog must be a JSON object`], warnings };
  }

  const sourceKeys = Object.keys(source);
  if (sourceKeys.length === 0) {
    errors.push(`${SOURCE_LANGUAGE}: catalog is empty`);
  }

  const pluralSourceKeys = new Map();
  for (const key of sourceKeys) {
    if (key.trim() === '') {
      errors.push(`${SOURCE_LANGUAGE}: catalog contains an empty key`);
    }
    if (typeof source[key] !== 'string' || source[key].trim() === '') {
      errors.push(`${SOURCE_LANGUAGE}: "${key}" must be a non-empty string`);
    } else {
      const sourceValuePlaceholders = placeholders(source[key]);
      const missing = [...placeholders(key)].filter(name => !sourceValuePlaceholders.has(name));
      if (missing.length) {
        errors.push(`${SOURCE_LANGUAGE}: "${key}" is missing ${missing.join(', ')}`);
      }
    }

    const base = pluralBase(key);
    if (base !== null && (!pluralSourceKeys.has(base) || key.endsWith('_other'))) {
      pluralSourceKeys.set(base, key);
    }
  }

  for (const [language, catalog] of Object.entries(catalogs)) {
    if (!isCatalog(catalog)) {
      errors.push(`${language}: catalog must be a JSON object`);
      continue;
    }

    const translatedKeys = new Set(Object.keys(catalog));

    for (const key of translatedKeys) {
      const referenceKey = Object.prototype.hasOwnProperty.call(source, key)
        ? key
        : (() => {
            const base = pluralBase(key);
            return base !== null && pluralSourceKeys.has(base) ? pluralSourceKeys.get(base) : null;
          })();

      if (referenceKey === null) {
        errors.push(`${language}: "${key}" does not exist in ${SOURCE_LANGUAGE}`);
        continue;
      }

      const value = catalog[key];
      if (typeof value !== 'string' || value.trim() === '') {
        errors.push(`${language}: "${key}" must be a non-empty string`);
        continue;
      }

      const expected = placeholders(source[referenceKey]);
      const actual = placeholders(value);
      const missing = [...expected].filter(name => !actual.has(name));
      const unknown = [...actual].filter(name => !expected.has(name));

      if (missing.length) {
        errors.push(`${language}: "${key}" is missing ${missing.join(', ')}`);
      }
      if (unknown.length) {
        errors.push(`${language}: "${key}" has unknown placeholders ${unknown.join(', ')}`);
      }
    }

    for (const key of sourceKeys) {
      if (!translatedKeys.has(key)) {
        warnings.push(`${language}: missing "${key}", ${SOURCE_LANGUAGE} will be shown`);
      }
    }
  }

  return { errors, warnings };
};
