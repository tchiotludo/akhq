import React from 'react';
import { useTranslation } from 'react-i18next';
import { changeLanguage, getAvailableLanguages } from './index';

const languageName = (language, displayLanguage) => {
  try {
    return new Intl.DisplayNames([displayLanguage], { type: 'language' }).of(language) ?? language;
  } catch {
    return language;
  }
};

/**
 * Language picker for the header. It is only rendered when more than one locale is available, so
 * installations with a single locale keep the interface unchanged.
 */
export default function LanguageSwitcher() {
  const { t, i18n } = useTranslation();
  const languages = getAvailableLanguages();

  if (languages.length < 2) return null;

  const current = languages.includes(i18n.language) ? i18n.language : languages[0];

  return (
    <select
      className="form-select form-select-sm d-inline-block w-auto me-2"
      aria-label={t('Language')}
      value={current}
      onChange={event => changeLanguage(event.target.value)}
    >
      {languages.map(language => (
        <option key={language} value={language}>
          {languageName(language, current)}
        </option>
      ))}
    </select>
  );
}
