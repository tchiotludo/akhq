/*eslint-disable*/
import React from 'react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { render } from '@testing-library/react';
import Table from './Table';

vi.mock('react-router-dom', () => ({
  useLocation: vi.fn(),
  useNavigate: vi.fn(),
  useNavigationType: vi.fn(),
  useParams: vi.fn(),
  Link: el => <div {...el}></div>
}));

const columns = [
  { id: 'name', accessor: 'name', colName: 'Name', type: 'text' },
  { id: 'count', accessor: 'count', colName: 'Count', type: 'text' }
];

const data = [
  { name: 'topic-a', count: 1 },
  { name: 'topic-b', count: 2 }
];

describe('Table sticky header', () => {
  const rect = Element.prototype.getBoundingClientRect;

  beforeEach(() => {
    Object.defineProperty(window, 'innerHeight', { value: 900, configurable: true });
    Element.prototype.getBoundingClientRect = function () {
      const header = this.tagName === 'THEAD';
      return {
        top: header ? 0 : 200,
        bottom: 0,
        left: 0,
        right: 0,
        width: 0,
        height: header ? 40 : 0,
        x: 0,
        y: 0,
        toJSON: () => ({})
      };
    };
  });

  afterEach(() => {
    Element.prototype.getBoundingClientRect = rect;
  });

  it('scrolls the rows in a wrapper that is capped to the viewport', () => {
    const { container } = render(<Table columns={columns} data={data} />);

    const wrapper = container.querySelector('.khq-table-sticky');
    expect(wrapper).not.toBeNull();
    expect(wrapper.classList.contains('table-responsive')).toBe(true);
    expect(wrapper.style.maxHeight).toBe('700px');
    expect(wrapper.querySelector('table')).not.toBeNull();
  });

  it('follows the size of the window', () => {
    const { container } = render(<Table columns={columns} data={data} />);

    Object.defineProperty(window, 'innerHeight', { value: 600, configurable: true });
    window.dispatchEvent(new Event('resize'));

    expect(container.querySelector('.khq-table-sticky').style.maxHeight).toBe('400px');
  });

  it('pins the column names under the group names', () => {
    const { container } = render(
      <Table
        has2Headers
        firstHeader={[{ colName: 'Topics', colSpan: 2 }]}
        columns={columns}
        data={data}
      />
    );

    const wrapper = container.querySelector('.khq-table-sticky');
    expect(wrapper.querySelectorAll('thead')).toHaveLength(2);
    expect(wrapper.style.getPropertyValue('--khq-first-header-height')).toBe('40px');
  });

  it('does not need an offset with a single header', () => {
    const { container } = render(<Table columns={columns} data={data} />);

    expect(
      container
        .querySelector('.khq-table-sticky')
        .style.getPropertyValue('--khq-first-header-height')
    ).toBe('');
  });
});
