import { describe, expect, it } from 'vitest';
import ShareGroupTopics from './ShareGroupTopics';

const columns = () => {
  const topics = new ShareGroupTopics({ clusterId: 'cluster-a', shareGroupId: 'workers' });
  return Object.fromEntries(
    topics.render().props.children.props.columns.map(column => [column.id, column])
  );
};

describe('ShareGroupTopics', () => {
  it('links the start offset to the topic data', () => {
    const cell = columns().startOffset.cell({ name: 'orders', partition: 1, startOffset: 8 });

    expect(cell.props.to).toBe('/ui/cluster-a/topic/orders/data?sort=Oldest&partition=1&after=1-7');
    expect(cell.props.children).toBe(8);
  });

  it('links offset 0 to the beginning of the partition', () => {
    const cell = columns().startOffset.cell({ name: 'orders', partition: 1, startOffset: 0 });

    expect(cell.props.to).toBe('/ui/cluster-a/topic/orders/data?sort=Oldest&partition=1');
  });

  it('shows a dash for partitions without a start offset or lag', () => {
    const { startOffset, lag } = columns();

    expect(startOffset.cell({ name: 'orders', partition: 0 }).props.children).toBe('-');
    expect(lag.cell({ name: 'orders', partition: 0, lag: null }).props.children).toBe('-');
    expect(lag.cell({ name: 'orders', partition: 0, lag: 0 }).props.children).toBe(
      (0).toLocaleString()
    );
  });
});
