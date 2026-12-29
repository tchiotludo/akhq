import React from 'react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, useLocation } from 'react-router-dom';
import AkhqRoutes from './AkhqRoutes';
import { get } from './api';

vi.mock('./api', async importOriginal => ({ ...(await importOriginal()), get: vi.fn() }));
vi.mock('../containers/Topic/TopicList', () => ({ default: () => <div>topic list</div> }));
vi.mock('../containers/Schema/SchemaList/SchemaList', () => ({
  default: () => <div>schema list</div>
}));

const CurrentPath = () => <div data-testid="path">{useLocation().pathname}</div>;

const renderHome = (roles, clusterIds) => {
  const clusters = clusterIds.map(id => ({ id, registry: true, connects: [], ksqldbs: [] }));
  get.mockImplementation(url => {
    if (url.endsWith('/api/me')) {
      return Promise.resolve({ data: { logged: true, username: 'user', roles } });
    }
    if (url.endsWith('/api/auths')) {
      return Promise.resolve({ status: 200, data: { loginEnabled: true } });
    }
    return Promise.resolve({ data: clusters });
  });

  render(
    <MemoryRouter initialEntries={['/ui']}>
      <AkhqRoutes />
      <CurrentPath />
    </MemoryRouter>
  );
};

const role = (resources, clusters, actions = ['READ']) => ({ resources, actions, clusters });

describe('AkhqRoutes home page', () => {
  beforeEach(() => {
    sessionStorage.clear();
  });

  afterEach(cleanup);

  it('opens the first cluster where the user can read topics', async () => {
    renderHome(
      [role(['SCHEMA'], ['.*']), role(['TOPIC'], ['prod-.*'])],
      ['dev', 'prod-eu', 'prod-us']
    );

    expect(await screen.findByText('topic list')).toBeDefined();
    expect(screen.getByTestId('path').textContent).toBe('/ui/prod-eu/topic');
  });

  it('selects the opened cluster in the sidebar', async () => {
    renderHome([role(['SCHEMA'], ['.*']), role(['TOPIC'], ['prod'])], ['dev', 'prod']);

    await screen.findByText('topic list');
    await waitFor(() => expect(document.querySelector('.badge.clusters').textContent).toBe('prod'));
    expect(screen.getByLabelText('Schema Registry').getAttribute('href')).toBe('/ui/prod/schema');
  });

  it('keeps the first cluster when the user can read it', async () => {
    renderHome([role(['TOPIC', 'SCHEMA'], ['.*'])], ['dev', 'prod']);

    await screen.findByText('topic list');
    expect(screen.getByTestId('path').textContent).toBe('/ui/dev/topic');
  });
});
