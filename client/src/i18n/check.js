#!/usr/bin/env node
import { readdir, readFile } from 'node:fs/promises';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { SOURCE_LANGUAGE, validateCatalogs } from './validate.js';

const localeDirectory = join(dirname(fileURLToPath(import.meta.url)), 'locales');

const readCatalog = async file => {
  const content = await readFile(join(localeDirectory, file), 'utf8');
  try {
    return JSON.parse(content);
  } catch (error) {
    throw new Error(`${file}: invalid JSON (${error.message})`);
  }
};

const main = async () => {
  const files = (await readdir(localeDirectory)).filter(file => file.endsWith('.json'));
  const catalogs = {};

  for (const file of files) {
    catalogs[file.slice(0, -'.json'.length)] = await readCatalog(file);
  }

  const source = catalogs[SOURCE_LANGUAGE];
  if (!source) {
    console.error(`error: ${SOURCE_LANGUAGE}.json is missing`);
    process.exitCode = 1;
    return;
  }

  const { [SOURCE_LANGUAGE]: _, ...translations } = catalogs;
  const { errors, warnings } = validateCatalogs(source, translations);

  warnings.forEach(warning => console.warn(`warning: ${warning}`));
  errors.forEach(error => console.error(`error: ${error}`));

  if (errors.length) {
    process.exitCode = 1;
    return;
  }

  const languages = Object.keys(catalogs).join(', ');
  console.log(`i18n: ${Object.keys(source).length} messages checked (${languages})`);
};

main().catch(error => {
  console.error(`error: ${error.message}`);
  process.exitCode = 1;
});
