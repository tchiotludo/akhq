/*eslint-disable*/
import React from 'react';
import { afterEach, describe, it, vi } from 'vitest';
import TopicProduce from './TopicProduce';
import { cleanup, fireEvent, render } from '@testing-library/react';
import Root from '../../../components/Root';
import { setProduceToTopicValues } from '../../../utils/localstorage';

vi.mock('./../../../prefix', () => ({
  default: () => ''
}));

// noinspection JSUnusedGlobalSymbols
vi.mock('react-router-dom', () => ({
  useLocation: vi.fn(),
  useNavigate: () => vi.fn(),
  useNavigationType: vi.fn(),
  useParams: () => ({ clusterId: '123', topicId: '456' })
}));

vi.mock('axios', async importActual => {
  const mod = await importActual();
  return {
    ...mod,
    default: {
      ...mod.default,
      isCancel: err => true
    }
  };
});

describe('TopicProduce', () => {
  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
    sessionStorage.removeItem('roles');
  });

  function renderWithSchema(registryType = 'CONFLUENT') {
    sessionStorage.setItem('roles', JSON.stringify({ SCHEMA: ['READ'] }));
    vi.spyOn(Root.prototype, 'getApi')
      .mockResolvedValueOnce({ data: [{ id: 0 }] })
      .mockResolvedValueOnce({ data: ['456-value'] })
      .mockResolvedValueOnce({ data: ['456'] });
    const post = vi.spyOn(Root.prototype, 'postApi').mockResolvedValue({});
    const form = render(<TopicProduce clusters={[{ id: '123', registryType }]} />);
    return { ...form, post };
  }

  it('uses the payload by default and warns when opting into header GUIDs', async ({ expect }) => {
    const { findByLabelText, getByRole, queryByRole, post } = renderWithSchema();
    const select = await findByLabelText('Schema ID location');
    expect(select.value).toBe('PAYLOAD');
    expect(queryByRole('alert')).toBeNull();
    const produce = getByRole('button', { name: 'Produce' });
    fireEvent.click(produce);
    expect(post.mock.calls[0][1].schemaIdLocation).toBe('PAYLOAD');

    fireEvent.change(select, { target: { value: 'HEADER' } });
    expect(getByRole('alert').textContent).toContain('all consumers');
    fireEvent.click(produce);
    expect(post.mock.calls[1][1].schemaIdLocation).toBe('HEADER');
  });

  it('does not offer Confluent headers for TIBCO', async ({ expect }) => {
    const { findByDisplayValue, queryByLabelText } = renderWithSchema('TIBCO');
    await findByDisplayValue('456-value');
    expect(queryByLabelText('Schema ID location')).toBeNull();
  });

  it('keeps ordinary copied headers without resending GUIDs as text', async ({ expect }) => {
    setProduceToTopicValues({
      partition: '0',
      key: 'one',
      value: '{}',
      headers: [
        { key: '__value_schema_id', value: 'd8282203-9419-4473-805d-154ca568af41' },
        { key: 'trace', value: 'abc' }
      ]
    });
    const { findByDisplayValue, getByRole, post } = renderWithSchema();
    await findByDisplayValue('trace');
    fireEvent.click(getByRole('button', { name: 'Produce' }));
    expect(post.mock.calls[0][1].headers).toEqual([{ key: 'trace', value: 'abc' }]);
  });

  it('should add a new header to headers list', ({ expect }) => {
    const element = <TopicProduce />;

    const { container, rerender } = render(element);
    const headers = container.querySelector('[data-testid="headers"]');

    const button = container.querySelector('[data-testid="button_0"]');
    button.click();

    rerender(element);

    expect(headers.children.length).toBe(2);
  });

  it('should remove a header from headers list', ({ expect }) => {
    const element = <TopicProduce />;

    const { container, rerender } = render(element);
    const headers = container.querySelector('[data-testid="headers"]');

    const button = container.querySelector('[data-testid="button_0"]');
    button.click();

    rerender(element);

    expect(headers.children.length).toBe(2);

    const button2 = container.querySelector('[data-testid="button_1"]');
    button2.click();

    rerender(element);

    expect(headers.children.length).toBe(1);
  });
});
