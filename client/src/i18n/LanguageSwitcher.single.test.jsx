import React from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, render, screen } from '@testing-library/react';
import LanguageSwitcher from './LanguageSwitcher';

vi.mock('./index', async importOriginal => {
  const actual = await importOriginal();
  return {
    ...actual,
    getAvailableLanguages: () => [actual.DEFAULT_LANGUAGE]
  };
});

afterEach(cleanup);

describe('LanguageSwitcher with a single locale', () => {
  it('renders nothing while a single locale is available', () => {
    render(<LanguageSwitcher />);

    expect(screen.queryByRole('combobox')).toBeNull();
  });
});
