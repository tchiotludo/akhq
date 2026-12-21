import React from 'react';
import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import Table from './Table';

describe('Table header keys', () => {
  it('keeps header cells mounted when a translated column name changes', () => {
    const columns = [{ id: 'host', accessor: 'host', colName: 'Broker endpoint', type: 'text' }];
    const data = [{ id: 1, host: 'broker:9092' }];
    const { rerender } = render(
      <MemoryRouter>
        <Table columns={columns} data={data} actions={[]} />
      </MemoryRouter>
    );
    const header = screen.getByRole('columnheader', { name: 'Broker endpoint' });

    rerender(
      <MemoryRouter>
        <Table
          columns={[{ ...columns[0], colName: 'Broker endpoint [xx]' }]}
          data={data}
          actions={[]}
        />
      </MemoryRouter>
    );

    expect(screen.getByRole('columnheader', { name: 'Broker endpoint [xx]' })).toBe(header);
  });
});
