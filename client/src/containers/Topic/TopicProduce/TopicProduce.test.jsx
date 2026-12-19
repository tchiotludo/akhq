/*eslint-disable*/
import React from 'react';
import { describe, it, vi } from 'vitest';
import TopicProduce, { TopicProduce as TopicProduceClass } from './TopicProduce';
import { render } from '@testing-library/react';

vi.mock('./../../../prefix', () => ({
  default: () => ''
}));

// noinspection JSUnusedGlobalSymbols
vi.mock('react-router-dom', () => ({
  useLocation: vi.fn(),
  useNavigate: vi.fn(),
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

  it('should preselect the subjects of the copied schema ids', async ({ expect }) => {
    const produce = {
      props: { params: { clusterId: 'c1', topicId: 'orders' } },
      schema: {},
      state: {
        formData: {},
        roles: { SCHEMA: ['READ'] },
        selectedKeySchema: undefined,
        selectedValueSchema: 'orders-value'
      },
      setState(update) {
        this.state = { ...this.state, ...update };
      },
      getApi: vi.fn(url => {
        const subject = url.includes('/schema/id/121?') ? 'com.example.Order' : 'com.example.Key';
        return Promise.resolve({ data: { subject } });
      })
    };
    produce.selectSchemaById = TopicProduceClass.prototype.selectSchemaById;

    await TopicProduceClass.prototype.initByTopicEvent.call(produce, {
      headers: [],
      keySchema: 7,
      valueSchema: 121,
      value: '{}'
    });

    expect(produce.getApi).toHaveBeenCalledWith(
      expect.stringContaining('/api/c1/schema/id/121?topic=orders')
    );
    expect(produce.state.selectedKeySchema).toBe('com.example.Key');
    expect(produce.state.selectedValueSchema).toBe('com.example.Order');
  });

  it('should keep the default subject when the copied record has no schema', async ({ expect }) => {
    const produce = {
      props: { params: { clusterId: 'c1', topicId: 'orders' } },
      schema: {},
      state: { formData: {}, roles: { SCHEMA: ['READ'] }, selectedValueSchema: 'orders-value' },
      setState(update) {
        this.state = { ...this.state, ...update };
      },
      getApi: vi.fn()
    };
    produce.selectSchemaById = TopicProduceClass.prototype.selectSchemaById;

    await TopicProduceClass.prototype.initByTopicEvent.call(produce, { headers: [], value: 'x' });

    expect(produce.getApi).not.toHaveBeenCalled();
    expect(produce.state.selectedValueSchema).toBe('orders-value');
  });
});
