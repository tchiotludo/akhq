import React from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, waitFor } from '@testing-library/react';
import ConsumerGroupUpdate from './ConsumerGroupUpdate';
import { get } from '../../../../utils/api';

vi.mock('../../../../utils/api', async importOriginal => ({
  ...(await importOriginal()),
  get: vi.fn()
}));

vi.mock('react-router-dom', () => ({
  useLocation: vi.fn(),
  useNavigate: vi.fn(),
  useNavigationType: vi.fn(),
  useParams: () => ({ clusterId: 'cluster-a', consumerGroupId: 'billing' })
}));

afterEach(cleanup);

// The date picker needs it and jsdom doesn't have it
vi.stubGlobal(
  'ResizeObserver',
  class {
    observe() {}
    unobserve() {}
    disconnect() {}
  }
);

const committed = (partition, lastOffset) => ({
  topic: 'orders',
  partition,
  offset: 10,
  firstOffset: 0,
  lastOffset
});

const chooseTimestamp = async found => {
  get.mockImplementation(async url => ({
    data: url.includes('/offsets/start')
      ? found
      : { offsets: [committed(0, 100), committed(1, 40)] }
  }));

  const { container, getByText } = render(<ConsumerGroupUpdate />);
  const values = () => [...container.querySelectorAll('input[type=number]')].map(i => i.value);
  await waitFor(() => expect(values()).toEqual(['10', '10']));

  fireEvent.click(getByText(/Filter Timestamp/));
  await waitFor(() => expect(container.querySelector('.react-datepicker__day')).not.toBeNull());
  fireEvent.click(container.querySelector('.react-datepicker__day'));

  return values;
};

describe('ConsumerGroupUpdate', () => {
  it('shows the offsets found for the chosen timestamp', async () => {
    const values = await chooseTimestamp([
      { topic: 'orders', partition: 0, offset: 72 },
      { topic: 'orders', partition: 1, offset: 0 }
    ]);
    await waitFor(() => expect(values()).toEqual(['72', '0']));
  });

  it('goes to the end of the partitions without a later record', async () => {
    const values = await chooseTimestamp([{ topic: 'orders', partition: 0, offset: 72 }]);
    await waitFor(() => expect(values()).toEqual(['72', '40']));
  });
});
