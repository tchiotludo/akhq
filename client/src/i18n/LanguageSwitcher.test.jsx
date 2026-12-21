import React from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import LanguageSwitcher from './LanguageSwitcher';
import { changeLanguage, registerLocale } from './index';
import { NodeRoles } from '../containers/Node/NodeList/NodeRoles';

vi.mock('./index', async importOriginal => {
  const actual = await importOriginal();
  return {
    ...actual,
    getAvailableLanguages: () => [actual.DEFAULT_LANGUAGE, 'xx']
  };
});

const FIXTURE_LANGUAGE = 'xx';

afterEach(async () => {
  cleanup();
  await changeLanguage('en');
});

function DraftInput() {
  const [value, setValue] = React.useState('');
  return (
    <input aria-label="Draft" value={value} onChange={event => setValue(event.target.value)} />
  );
}

describe('LanguageSwitcher', () => {
  it('lists locales and switches the interface without a reload', async () => {
    registerLocale(FIXTURE_LANGUAGE, {
      Language: 'Language [xx]',
      Broker: 'Broker [xx]',
      Controller: 'Controller [xx]'
    });
    render(
      <>
        <LanguageSwitcher />
        <NodeRoles broker={true} controller={true} />
        <DraftInput />
      </>
    );

    expect(screen.getByText('Broker')).toBeTruthy();
    expect(screen.getAllByRole('option')).toHaveLength(2);
    const input = screen.getByLabelText('Draft');
    await userEvent.type(input, 'topic-1');

    await userEvent.selectOptions(screen.getByRole('combobox'), FIXTURE_LANGUAGE);

    expect(screen.getByText('Broker [xx]')).toBeTruthy();
    expect(screen.getByText('Controller [xx]')).toBeTruthy();
    expect(document.documentElement.lang).toBe(FIXTURE_LANGUAGE);
    expect(screen.getByLabelText('Draft')).toBe(input);
    expect(input.value).toBe('topic-1');
  });
});
