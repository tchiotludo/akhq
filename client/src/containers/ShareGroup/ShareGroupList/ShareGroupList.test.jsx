import { describe, expect, it, vi } from 'vitest';
import { ShareGroupList } from './ShareGroupList';
import constants from '../../../utils/constants';

vi.mock('react-toastify', () => ({ toast: { success: vi.fn(), error: vi.fn() } }));

const createShareGroupList = (state, locationSearch = '') => {
  const list = new ShareGroupList({
    params: { clusterId: 'cluster-a' },
    router: { navigate: vi.fn() },
    location: { pathname: '/ui/cluster-a/share-group', search: locationSearch }
  });

  list.state = {
    ...list.state,
    selectedCluster: 'cluster-a',
    ...state
  };
  list.setState = (update, callback) => {
    const nextState = typeof update === 'function' ? update(list.state) : update;
    list.state = { ...list.state, ...nextState };
    callback?.();
  };
  list.getShareGroups = vi.fn();

  return list;
};

describe('ShareGroupList search submission', () => {
  it('refreshes in place when re-submitting an unchanged search', () => {
    const list = createShareGroupList({ search: 'abc', pageNumber: 1 }, '?search=abc&page=1');

    list.handleSearch({ searchData: { search: 'abc' } });

    expect(list.props.router.navigate).not.toHaveBeenCalled();
    expect(list.getShareGroups).toHaveBeenCalledOnce();
  });

  it('navigates to the share group list when the search changes', () => {
    const list = createShareGroupList({ search: 'abc', pageNumber: 1 }, '?search=abc&page=1');

    list.handleSearch({ searchData: { search: 'xyz' } });

    expect(list.props.router.navigate).toHaveBeenCalledWith(
      { pathname: '/ui/cluster-a/share-group', search: 'search=xyz&page=1' },
      { replace: false }
    );
    expect(list.getShareGroups).not.toHaveBeenCalled();
  });
});

describe('ShareGroupList rows', () => {
  it('maps share groups to table rows', () => {
    const list = createShareGroupList({});

    list.handleShareGroups([
      {
        id: 'workers',
        state: 'Stable',
        coordinator: { id: 1 },
        members: [{ id: 'a' }, { id: 'b' }],
        offsets: [{ topic: 'orders', partition: 0, startOffset: 3, lag: 4 }]
      },
      { id: 'idle', state: 'Empty', coordinator: { id: 1 } }
    ]);

    expect(list.state.shareGroups.map(group => [group.id, group.members])).toEqual([
      ['workers', 2],
      ['idle', 0]
    ]);
    expect(Object.keys(list.state.shareGroups[0].topics)).toEqual(['orders']);
    expect(list.state.shareGroups[1].topics).toEqual({});
    expect(list.state.loading).toBe(false);
  });

  it('shows the summed lag per topic, or a dash when there is none', () => {
    const list = createShareGroupList({});

    const [withLag, withoutLag] = list.handleTopics('workers', {
      orders: [
        { topic: 'orders', partition: 0, lag: 1500 },
        { topic: 'orders', partition: 1, lag: 500 }
      ],
      payments: [{ topic: 'payments', partition: 0 }]
    });

    expect(withLag.props.to).toBe('/ui/cluster-a/topic/orders');
    expect(withLag.props.children.at(-1).props.children).toEqual([
      'Lag: ',
      (2000).toLocaleString()
    ]);
    expect(withoutLag.props.children.at(-1).props.children).toEqual(['Lag: ', '-']);
  });

  it('marks stable groups as healthy', () => {
    const list = createShareGroupList({});

    expect(list.handleState('Stable').props.className).toBe('badge bg-success');
    expect(list.handleState('Empty').props.className).toBe('badge bg-warning');
  });
});

describe('ShareGroupList delete', () => {
  it('only offers delete with the DELETE permission', () => {
    const readOnly = createShareGroupList({ roles: { CONSUMER_GROUP: ['READ'] } });
    const admin = createShareGroupList({ roles: { CONSUMER_GROUP: ['READ', 'DELETE'] } });

    const actions = list => list.render().props.children[2].props.actions;

    expect(actions(readOnly)).toEqual([constants.TABLE_DETAILS]);
    expect(actions(admin)).toEqual([constants.TABLE_DELETE, constants.TABLE_DETAILS]);
  });

  it('encodes the group id once', async () => {
    const list = createShareGroupList({ groupToDelete: { id: 'team/50%off' } });
    list.removeApi = vi.fn().mockResolvedValue({});

    await list.deleteShareGroup();

    expect(list.removeApi).toHaveBeenCalledWith(
      expect.stringMatching(/\/cluster-a\/share-group\/team%2F50%25off$/)
    );
    expect(list.state.showDeleteModal).toBe(false);
    expect(list.getShareGroups).toHaveBeenCalledOnce();
  });
});
