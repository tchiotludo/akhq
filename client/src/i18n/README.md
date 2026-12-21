# Frontend localization

The client uses [i18next](https://www.i18next.com/) with
[react-i18next](https://react.i18next.com/). English is the source language: the key of a message
is its English text, and the English catalog is the fallback for every other language.

## Adding a locale

1. Copy `locales/en.json` to `locales/<language>.json` and translate the values. Leave the keys
   untouched.
2. Run `npm run check:i18n` to validate the catalog.
3. That's it. The catalog is bundled by Vite, the language picker in the header appears as soon as
   more than one locale is available, and the selected language is kept in `localStorage` under
   `akhq.language`.

A catalog does not have to be complete. Missing messages are shown in English, so a partial
translation can be shipped and extended later. The checker reports them as warnings.

## Using messages

```jsx
import { useTranslation } from 'react-i18next';

export default function NodeRoles({ broker }) {
  const { t } = useTranslation();
  return broker ? <span className="badge text-bg-info">{t('Broker')}</span> : null;
}
```

Class components receive `t` from the `withTranslation()` HOC:

```jsx
export default withRouter(withTranslation()(NodesList));
```

Values are passed as interpolation options:

```jsx
t('Current theme: {{theme}}. Switch to {{nextTheme}} mode', { theme, nextTheme });
```

## Conventions

- Translate user-visible interface text only. Resource names, enum values, Kafka payloads, CSS
  classes, dates and backend messages stay as they are.
- Call `t()` during render. Do not store translated text in state, class fields or module-level
  constants, otherwise the interface keeps the old language after a switch.
- Use the English text as the key. Use a semantic key (for example `topic.copy.count`) only where
  the source text is a poor key: plurals, or the same English text with different meanings.
  Semantic keys are also flat strings.
- Keep messages whole. Do not concatenate translated fragments or split a sentence into several
  keys.
- Add a plural with i18next suffixes (`topic.copy.count_one`, `topic.copy.count_other`) and pass
  `{ count }`.

## Checks

`npm run check:i18n` validates every catalog in `locales/`:

- invalid JSON and non-string values are errors;
- a key that does not exist in `en.json` is an error (stale translations);
- interpolation placeholders must match the source message;
- missing messages are warnings only.

## Runtime catalogs

`registerLocale(language, catalog)` adds a catalog at runtime. Call it before the first render, or
trigger a re-render afterwards; the picker lists the locale the next time it renders. It is
intended for builds that ship additional locales outside this repository.
