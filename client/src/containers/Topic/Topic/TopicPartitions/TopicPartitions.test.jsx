import { describe, expect, it } from 'vitest';
import TopicPartitions from './TopicPartitions';

const buildTopicPartitions = () => {
  const component = new TopicPartitions({ clusterId: 'local', topic: 'events' });

  component.setState = state => {
    component.state = { ...component.state, ...state };
  };

  return component;
};

const partition = {
  id: 0,
  topic: 'events',
  firstOffset: 0,
  lastOffset: 10,
  logDirSize: 0,
  leader: { id: 0, leader: true, inSyncReplicas: false, host: 'broker', port: 9093 }
};

describe('TopicPartitions', () => {
  it('renders a badge per replica node', () => {
    const component = buildTopicPartitions();
    component.handleData([
      {
        ...partition,
        nodes: [
          { id: 0, inSyncReplicas: true },
          { id: 1, inSyncReplicas: false }
        ]
      }
    ]);

    const badges = component.handleReplicas(component.state.data[0].replicas);
    expect(badges).toHaveLength(2);
    expect(badges[0].props.className).toContain('bg-success');
    expect(badges[1].props.className).toContain('bg-danger');
  });

  it('handles partitions without replica nodes (e.g. Azure Event Hubs)', () => {
    const component = buildTopicPartitions();
    component.handleData([partition]);

    expect(component.state.loading).toBe(false);
    expect(component.state.data[0].replicas).toEqual([]);
    expect(component.handleReplicas(component.state.data[0].replicas)).toEqual([]);
  });
});
