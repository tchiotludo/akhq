import { beforeEach, describe, expect, it, vi } from 'vitest';
import { toast } from 'react-toastify';
import { ShareGroupUpdate } from './ShareGroupUpdate';

vi.mock('react-toastify', () => ({ toast: { success: vi.fn(), error: vi.fn() } }));

const createShareGroupUpdate = () => {
  const form = new ShareGroupUpdate({
    params: { clusterId: 'cluster-a', shareGroupId: 'team/workers' }
  });
  form.state = { ...form.state, clusterId: 'cluster-a', shareGroupId: 'team/workers' };
  form.setState = (update, callback) => {
    form.state = { ...form.state, ...update };
    callback?.();
  };
  return form;
};

const group = {
  members: [],
  offsets: [
    { topic: 'order-events', partition: 0, startOffset: 0, firstOffset: 0, lastOffset: 10 },
    { topic: 'order-events', partition: 1, firstOffset: 2, lastOffset: 8 },
    { topic: 'payments', partition: 0, startOffset: 5, firstOffset: 0, lastOffset: 20 }
  ]
};

const loadGroup = async form => {
  form.getApi = vi.fn().mockResolvedValue({ data: group });
  await form.getShareGroup();
};

describe('ShareGroupUpdate', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('fills the form with start offsets and leaves unstarted partitions empty', async () => {
    const form = createShareGroupUpdate();

    await loadGroup(form);

    expect(form.getApi).toHaveBeenCalledWith(
      expect.stringMatching(/\/cluster-a\/share-group\/team%2Fworkers$/)
    );
    expect(form.state.formData).toEqual({
      'order-events-0': '0',
      'order-events-1': '',
      'payments-0': '5'
    });
    expect(form.state.checked).toEqual({ 'order-events': false, payments: false });
    expect(form.state.hasMembers).toBe(false);
  });

  it('only validates the checked topics', async () => {
    const form = createShareGroupUpdate();
    await loadGroup(form);
    form.state.formData['payments-0'] = '99';

    expect(form.validate()).toBeNull();

    form.state.checked = { 'order-events': false, payments: true };

    expect(Object.keys(form.validate())).toEqual(['payments-0']);
  });

  it('accepts empty partitions and rejects offsets outside the topic or not whole', async () => {
    const form = createShareGroupUpdate();
    await loadGroup(form);
    form.state.checked = { 'order-events': true, payments: false };

    form.state.formData = { ...form.state.formData, 'order-events-0': '0', 'order-events-1': '' };
    expect(form.validate()).toBeNull();

    form.state.formData = { ...form.state.formData, 'order-events-1': '1' };
    expect(Object.keys(form.validate())).toEqual(['order-events-1']);

    form.state.formData = { ...form.state.formData, 'order-events-1': '2.5' };
    expect(Object.keys(form.validate())).toEqual(['order-events-1']);
  });

  it('sends the checked partitions that have an offset', async () => {
    const form = createShareGroupUpdate();
    await loadGroup(form);

    const body = form.createSubmitBody(
      { 'order-events-0': '0', 'order-events-1': '', 'payments-0': '7' },
      { 'order-events': true, payments: false }
    );

    expect(body).toEqual([{ topic: 'order-events', partition: 0, offset: 0 }]);
  });

  it('resets every partition to the first or last offset', async () => {
    const form = createShareGroupUpdate();
    await loadGroup(form);

    form.resetTo(form.state.firstOffsets);
    expect(form.state.formData).toEqual({
      'order-events-0': '0',
      'order-events-1': '2',
      'payments-0': '0'
    });

    form.resetTo(form.state.lastOffsets);
    expect(form.state.formData).toEqual({
      'order-events-0': '10',
      'order-events-1': '8',
      'payments-0': '20'
    });
  });

  it('fills the offsets found for a timestamp', async () => {
    const form = createShareGroupUpdate();
    await loadGroup(form);
    form.getApi = vi.fn().mockResolvedValue({
      data: [{ topic: 'order-events', partition: 1, offset: 4 }]
    });

    await form.getOffsetsByTimestamp(new Date(2026, 0, 2, 3, 4, 5));

    expect(form.getApi.mock.calls[0][0]).toMatch(
      /\/share-group\/team%2Fworkers\/offsets\/start\?timestamp=2026-01-02T/
    );
    expect(form.state.formData['order-events-1']).toBe('4');
    expect(form.state.formData['payments-0']).toBe('5');
  });

  it('posts the offsets and reloads the group', async () => {
    const form = createShareGroupUpdate();
    await loadGroup(form);
    form.state.checked = { 'order-events': true, payments: false };
    form.postApi = vi.fn().mockResolvedValue({});

    await form.doSubmit();

    expect(form.postApi).toHaveBeenCalledWith(
      expect.stringMatching(/\/share-group\/team%2Fworkers\/offsets$/),
      [{ topic: 'order-events', partition: 0, offset: 0 }]
    );
    expect(toast.success).toHaveBeenCalledOnce();
    expect(form.getApi).toHaveBeenCalledTimes(2);
  });

  it('does not report success when Kafka refuses the change', async () => {
    const form = createShareGroupUpdate();
    await loadGroup(form);
    form.state.checked = { 'order-events': true, payments: false };
    form.postApi = vi.fn().mockRejectedValue(new Error('group is not empty'));

    await form.doSubmit();

    expect(toast.success).not.toHaveBeenCalled();
    expect(form.getApi).toHaveBeenCalledOnce();
  });

  it('does not post when no checked partition has an offset', async () => {
    const form = createShareGroupUpdate();
    await loadGroup(form);
    form.postApi = vi.fn();

    await form.doSubmit();

    expect(form.postApi).not.toHaveBeenCalled();
    expect(toast.error).toHaveBeenCalledOnce();
  });

  it('warns when the group has members', async () => {
    const form = createShareGroupUpdate();
    form.getApi = vi.fn().mockResolvedValue({ data: { ...group, members: [{ id: 'a' }] } });

    await form.getShareGroup();

    expect(form.render().props.children[1].props.className).toBe('alert alert-warning');
  });
});
