import { describe, expect, it, vi } from 'vitest';
import { ShareGroupOffsetDelete } from './ShareGroupOffsetDelete';

vi.mock('react-toastify', () => ({ toast: { success: vi.fn(), error: vi.fn() } }));

const createShareGroupOffsetDelete = () => {
  const page = new ShareGroupOffsetDelete({
    params: { clusterId: 'cluster-a', shareGroupId: 'team/workers' }
  });
  page.state = { ...page.state, clusterId: 'cluster-a', shareGroupId: 'team/workers' };
  page.setState = (update, callback) => {
    page.state = { ...page.state, ...update };
    callback?.();
  };
  return page;
};

describe('ShareGroupOffsetDelete', () => {
  it('lists the topics of the share group', async () => {
    const page = createShareGroupOffsetDelete();
    page.getApi = vi.fn().mockResolvedValue({ data: { topics: ['orders', 'payments'] } });

    await page.getTopics();

    expect(page.state.topicIds).toEqual([{ topic: 'orders' }, { topic: 'payments' }]);
    expect(page.state.hasMembers).toBe(false);
  });

  it('warns when the group has members', async () => {
    const page = createShareGroupOffsetDelete();
    page.getApi = vi
      .fn()
      .mockResolvedValue({ data: { topics: ['orders'], members: [{ id: 'a' }] } });

    await page.getTopics();

    expect(page.render().props.children[1].props.className).toBe('alert alert-warning');
  });

  it('deletes the offsets of one topic', async () => {
    const page = createShareGroupOffsetDelete();
    page.getApi = vi.fn().mockResolvedValue({ data: { topics: [] } });
    page.removeApi = vi.fn().mockResolvedValue({});
    page.state.deleteAllOffsetsForTopic = 'orders.v1';

    await page.deleteOffsets();

    expect(page.removeApi).toHaveBeenCalledWith(
      expect.stringMatching(/\/cluster-a\/share-group\/team%2Fworkers\/topic\/orders\.v1$/)
    );
    expect(page.state.showDeleteModal).toBe(false);
  });
});
