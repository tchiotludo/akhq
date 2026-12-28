import React from 'react';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import Schema from './Schema';
import { get } from '../../../utils/api';

vi.mock('../../../utils/api', async importOriginal => ({
  ...(await importOriginal()),
  get: vi.fn()
}));

describe('Schema with reserved characters in the subject', () => {
  beforeEach(() => {
    sessionStorage.setItem('roles', JSON.stringify({ SCHEMA: ['READ', 'UPDATE'] }));
    get.mockReset();
    get.mockImplementation(url =>
      Promise.resolve({
        data: url.endsWith('/version')
          ? []
          : { subject: 'any', compatibilityLevel: 'NONE', schemaType: 'AVRO', schema: '"string"' }
      })
    );
  });

  afterEach(cleanup);

  it.each(['google/protobuf/any.proto', 'a+b', 'a%b', 'a%25b', 'a b'])(
    'loads %s',
    async subject => {
      const encoded = encodeURIComponent(subject);
      render(
        <MemoryRouter initialEntries={[`/ui/cluster-a/schema/details/${encoded}`]}>
          <Routes>
            <Route path="/ui/:clusterId/schema/details/:schemaId/:tab?" element={<Schema />} />
          </Routes>
        </MemoryRouter>
      );

      await waitFor(() => expect(get.mock.calls.length).toBeGreaterThanOrEqual(2));
      const paths = get.mock.calls.map(([url]) => url.substring(url.indexOf('/schema/')));
      expect(new Set(paths)).toEqual(
        new Set([
          `/schema/${encodeURIComponent(encoded)}`,
          `/schema/${encodeURIComponent(encoded)}/version`
        ])
      );
      expect(screen.getByText(`Schema: ${subject}`)).toBeTruthy();
      expect(screen.getByText('Details').getAttribute('href')).toBe(
        `/ui/cluster-a/schema/details/${encoded}/update`
      );
    }
  );
});
