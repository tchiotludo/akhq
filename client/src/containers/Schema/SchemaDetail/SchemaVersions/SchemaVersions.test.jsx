import React from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import Root from '../../../../components/Root';
import SchemaVersions from './SchemaVersions';

vi.mock('react-toastify', () => ({ toast: { success: vi.fn() } }));

describe('SchemaVersions', () => {
  afterEach(() => {
    cleanup();
    sessionStorage.clear();
    vi.restoreAllMocks();
  });

  it('goes back to the schema list after deleting a version', async () => {
    sessionStorage.setItem('roles', JSON.stringify({ SCHEMA: ['READ', 'DELETE_VERSION'] }));
    const removeApi = vi.spyOn(Root.prototype, 'removeApi').mockResolvedValue({});
    render(
      <MemoryRouter initialEntries={['/ui/cluster-a/schema/details/orders-value/versions']}>
        <Routes>
          <Route
            path="/ui/:clusterId/schema/details/:schemaId/versions"
            element={
              <SchemaVersions
                clusterId="cluster-a"
                schemaName="orders-value"
                schemas={[{ id: 7, version: 1, schema: '"string"' }]}
              />
            }
          />
          <Route path="/ui/:clusterId/schema" element="schema list" />
        </Routes>
      </MemoryRouter>
    );

    fireEvent.click(await screen.findByTitle('Delete'));
    fireEvent.click(screen.getByText('OK'));

    expect(await screen.findByText('schema list')).toBeTruthy();
    expect(removeApi.mock.calls[0][0]).toContain('/cluster-a/schema/orders-value/version/1');
  });
});
