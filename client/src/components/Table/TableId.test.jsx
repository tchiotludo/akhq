import React, { useState } from 'react';
import { MemoryRouter } from 'react-router-dom';
import { cleanup, fireEvent, render } from '@testing-library/react';
import { afterEach, expect, it } from 'vitest';
import Table from './Table';

afterEach(cleanup);

function Partitions() {
  const [data, setData] = useState([
    { id: 0, offsets: '0 ⤑ 100' },
    { id: 1, offsets: '0 ⤑ 7' },
    { id: 2, offsets: '0 ⤑ 40' }
  ]);

  return (
    <Table
      columns={[
        { id: 'id', accessor: 'id', colName: 'Id', type: 'text', sortable: true },
        { id: 'offsets', accessor: 'offsets', colName: 'Offsets', type: 'text' }
      ]}
      data={data}
      updateData={sorted => setData([...sorted])}
    />
  );
}

it('keeps the id 0 when the rows are sorted', () => {
  const { container } = render(
    <MemoryRouter>
      <Partitions />
    </MemoryRouter>
  );
  const rows = () =>
    [...container.querySelectorAll('tbody tr')].map(row =>
      [...row.children].map(cell => cell.textContent).join(': ')
    );

  fireEvent.click(container.querySelector('thead svg'));
  expect(rows()).toEqual(['2: 0 ⤑ 40', '1: 0 ⤑ 7', '0: 0 ⤑ 100']);

  fireEvent.click(container.querySelector('thead svg'));
  expect(rows()).toEqual(['0: 0 ⤑ 100', '1: 0 ⤑ 7', '2: 0 ⤑ 40']);
});
