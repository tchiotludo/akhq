import i18next from 'i18next';
import { initReactI18next } from 'react-i18next';
import { SOURCE_LANGUAGE } from './validate';

const localeModules = import.meta.glob('./locales/*.json', { eager: true });

export const DEFAULT_LANGUAGE = SOURCE_LANGUAGE;
export const LANGUAGE_STORAGE_KEY = 'akhq.language';

// A null prototype keeps language lookups from matching Object.prototype keys.
const catalogs = Object.assign(
  Object.create(null),
  Object.fromEntries(
    Object.entries(localeModules).map(([file, module]) => [
      file.slice(file.lastIndexOf('/') + 1, -'.json'.length),
      module.default
    ])
  )
);

const hasLanguage = language => Object.prototype.hasOwnProperty.call(catalogs, language);

const readStoredLanguage = () => {
  if (typeof window === 'undefined') return null;
  try {
    return window.localStorage.getItem(LANGUAGE_STORAGE_KEY);
  } catch {
    return null;
  }
};

const storeLanguage = language => {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.setItem(LANGUAGE_STORAGE_KEY, language);
  } catch {
    // Storage may be blocked; the language still applies to the current page.
  }
};

// A stored language is only used when its catalog is available; anything else falls back.
export const resolveLanguage = language => (hasLanguage(language) ? language : DEFAULT_LANGUAGE);

const initialLanguage = resolveLanguage(readStoredLanguage());

i18next.use(initReactI18next).init({
  resources: Object.fromEntries(
    Object.entries(catalogs).map(([language, catalog]) => [language, { translation: catalog }])
  ),
  lng: initialLanguage,
  fallbackLng: DEFAULT_LANGUAGE,
  // Keys are flat source strings, so dots and colons are part of the key, not a path.
  keySeparator: false,
  nsSeparator: false,
  returnEmptyString: false,
  interpolation: {
    escapeValue: false
  },
  react: {
    useSuspense: false
  }
});

const syncDocumentLanguage = language => {
  if (typeof document !== 'undefined') document.documentElement.lang = language;
};

i18next.on('languageChanged', syncDocumentLanguage);
syncDocumentLanguage(initialLanguage);

export const getAvailableLanguages = () => [
  DEFAULT_LANGUAGE,
  ...Object.keys(catalogs)
    .filter(language => language !== DEFAULT_LANGUAGE)
    .sort()
];

export const getLanguage = () => i18next.language;

export const registerLocale = (language, catalog) => {
  if (!language || typeof catalog !== 'object' || catalog === null) return false;
  catalogs[language] = catalog;
  i18next.addResourceBundle(language, 'translation', catalog, true, true);
  if (i18next.language === DEFAULT_LANGUAGE && readStoredLanguage() === language) {
    i18next.changeLanguage(language);
  }
  return true;
};

export const changeLanguage = language => {
  if (!hasLanguage(language)) return Promise.resolve(i18next.language);
  storeLanguage(language);
  return i18next.changeLanguage(language);
};

export default i18next;
