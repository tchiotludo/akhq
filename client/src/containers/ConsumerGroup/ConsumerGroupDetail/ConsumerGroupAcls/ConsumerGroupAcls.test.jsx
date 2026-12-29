import { describe, expect, it, vi } from 'vitest';
import ConsumerGroupAcls from './ConsumerGroupAcls';
import { uriConsumerGroupAcls, uriShareGroupAcls } from '../../../../utils/endpoints';

const load = async props => {
  const acls = new ConsumerGroupAcls({
    clusterId: 'cluster-a',
    consumerGroupId: 'group-a',
    ...props
  });
  acls.getApi = vi.fn().mockResolvedValue({ data: [] });
  acls.setState = vi.fn();
  await acls.getAcls();
  return acls.getApi;
};

describe('ConsumerGroupAcls', () => {
  it('loads consumer group acls by default', async () => {
    expect(await load({})).toHaveBeenCalledWith(uriConsumerGroupAcls('cluster-a', 'group-a'));
  });

  it('loads from the given endpoint when one is passed', async () => {
    const uri = uriShareGroupAcls('cluster-a', 'group-a');

    expect(await load({ aclsUri: uri })).toHaveBeenCalledWith(uri);
  });
});
