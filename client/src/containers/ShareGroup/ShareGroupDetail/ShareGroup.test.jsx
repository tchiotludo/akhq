import { describe, expect, it, vi } from 'vitest';
import { ShareGroup } from './ShareGroup';

const createShareGroup = (shareGroupId, pathname) => {
  const shareGroup = new ShareGroup({
    params: { clusterId: 'cluster-a', shareGroupId },
    router: { navigate: vi.fn() },
    location: { pathname }
  });
  shareGroup.setState = (update, callback) => {
    shareGroup.state = { ...shareGroup.state, ...update };
    callback?.();
  };
  return shareGroup;
};

describe('ShareGroup', () => {
  it('opens the topics tab by default', () => {
    const shareGroup = createShareGroup('workers', '/ui/cluster-a/share-group/workers');

    shareGroup.componentDidMount();

    expect(shareGroup.props.router.navigate).toHaveBeenCalledWith(
      { pathname: '/ui/cluster-a/share-group/workers/topics' },
      { replace: true }
    );
  });

  it('keeps ids with special characters in one path segment', () => {
    const shareGroup = createShareGroup(
      'team/50%off',
      '/ui/cluster-a/share-group/team%2F50%25off/members'
    );

    shareGroup.componentDidMount();

    expect(shareGroup.props.router.navigate).toHaveBeenCalledWith(
      { pathname: '/ui/cluster-a/share-group/team%2F50%25off/members' },
      { replace: true }
    );
    expect(shareGroup.render().props.children[0].props.title).toBe('Share Group: team/50%off');
  });
});

describe('ShareGroup offset buttons', () => {
  const buttons = roles => {
    const shareGroup = createShareGroup('team/workers', '/ui/cluster-a/share-group/team%2Fworkers');
    shareGroup.state.roles = roles;
    const aside = shareGroup.render().props.children[2];
    return aside
      ? aside.props.children.props.children.filter(Boolean).map(link => link.props.to)
      : [];
  };

  it('links to the offset pages the user may use', () => {
    expect(buttons({ CONSUMER_GROUP: ['READ', 'DELETE_OFFSET', 'UPDATE_OFFSET'] })).toEqual([
      '/ui/cluster-a/share-group/team%2Fworkers/offsetsdelete',
      '/ui/cluster-a/share-group/team%2Fworkers/offsets'
    ]);
    expect(buttons({ CONSUMER_GROUP: ['READ', 'UPDATE_OFFSET'] })).toEqual([
      '/ui/cluster-a/share-group/team%2Fworkers/offsets'
    ]);
  });

  it('hides them for read-only users', () => {
    expect(buttons({ CONSUMER_GROUP: ['READ'] })).toEqual([]);
  });
});
