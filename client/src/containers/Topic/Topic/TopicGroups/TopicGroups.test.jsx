import { describe, expect, it } from 'vitest';
import { TopicGroups } from './TopicGroups';

describe('TopicGroups theme styles', () => {
  it('uses theme-aware styles for topic and lag pills', () => {
    const topicGroups = new TopicGroups({});
    topicGroups.state = { selectedCluster: 'cluster-a' };

    const [topicLink] = topicGroups.handleTopics({ 'topic-a': 12 });
    const lagBadge = topicLink.props.children.at(-1);

    expect(topicLink.props.className).toContain('btn-theme-secondary');
    expect(lagBadge.props.className).toContain('badge-theme-secondary');
  });
});

describe('TopicGroups lag', () => {
  it('counts every partition when the group has not committed some of them', () => {
    const topics = new TopicGroups({}).groupTopics([
      { topic: 'orders', partition: 0, offsetLag: 90 },
      { topic: 'orders', partition: 1 },
      { topic: 'orders', partition: 2, offsetLag: 30 },
      { topic: 'clicks', partition: 0, offsetLag: 5 },
      { topic: 'clicks', partition: 1 }
    ]);

    expect(topics).toEqual({ orders: 120, clicks: 5 });
  });
});
