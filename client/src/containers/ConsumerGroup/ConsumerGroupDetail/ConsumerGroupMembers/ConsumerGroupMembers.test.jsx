import { describe, expect, it, vi } from 'vitest';
import ConsumerGroupMembers from './ConsumerGroupMembers';
import { uriConsumerGroupMembers, uriShareGroupMembers } from '../../../../utils/endpoints';

const load = async props => {
  const members = new ConsumerGroupMembers({
    clusterId: 'cluster-a',
    consumerGroupId: 'group-a',
    ...props
  });
  members.getApi = vi.fn().mockResolvedValue({ data: [] });
  members.setState = vi.fn();
  await members.getConsumerGroupMembers();
  return members.getApi;
};

describe('ConsumerGroupMembers', () => {
  it('loads consumer group members by default', async () => {
    expect(await load({})).toHaveBeenCalledWith(uriConsumerGroupMembers('cluster-a', 'group-a'));
  });

  it('loads from the given endpoint when one is passed', async () => {
    const uri = uriShareGroupMembers('cluster-a', 'group-a');

    expect(await load({ membersUri: uri })).toHaveBeenCalledWith(uri);
  });
});
