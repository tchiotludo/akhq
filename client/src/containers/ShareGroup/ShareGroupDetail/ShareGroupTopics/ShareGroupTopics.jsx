import React from 'react';
import Table from '../../../../components/Table';
import { uriShareGroupOffsets } from '../../../../utils/endpoints';
import { Link } from 'react-router-dom';
import Root from '../../../../components/Root';

class ShareGroupTopics extends Root {
  state = {
    data: [],
    loading: true
  };

  componentDidMount() {
    this.getShareGroupTopics();
  }

  async getShareGroupTopics() {
    const { clusterId, shareGroupId } = this.props;

    const offsets = await this.getApi(uriShareGroupOffsets(clusterId, shareGroupId));
    this.handleData(offsets.data);
  }

  handleData(offsets) {
    const data = offsets.map(offset => ({
      name: offset.topic,
      partition: offset.partition,
      startOffset: offset.startOffset,
      lag: offset.lag
    }));
    this.setState({ data, loading: false });
  }

  render() {
    const { data, loading } = this.state;
    const { clusterId } = this.props;
    return (
      <div>
        <Table
          loading={loading}
          columns={[
            {
              id: 'name',
              accessor: 'name',
              colName: 'Name',
              type: 'text',
              sortable: true,
              cell: (obj, col) => {
                return (
                  <Link to={`/ui/${clusterId}/topic/${obj[col.accessor]}`}>
                    {obj[col.accessor]}
                  </Link>
                );
              }
            },
            {
              id: 'partition',
              accessor: 'partition',
              colName: 'Partition',
              type: 'text',
              sortable: true
            },
            {
              id: 'startOffset',
              accessor: 'startOffset',
              colName: 'Start offset',
              type: 'text',
              cell: obj => {
                // No start offset yet: the group has not started consuming this partition
                if (obj.startOffset === undefined || obj.startOffset === null) {
                  return <label>-</label>;
                }
                const href = `/ui/${clusterId}/topic/${obj.name}/data?sort=Oldest&partition=${obj.partition}`;
                // Records from the start offset on: offset 0 is already the first record
                const after =
                  obj.startOffset > 0 ? `&after=${obj.partition}-${obj.startOffset - 1}` : '';
                return <Link to={href + after}>{obj.startOffset}</Link>;
              }
            },
            {
              id: 'lag',
              accessor: 'lag',
              colName: 'Lag',
              type: 'text',
              cell: obj => {
                if (obj.lag === undefined || obj.lag === null) {
                  return <label>-</label>;
                }
                return <label>{Number(obj.lag).toLocaleString()}</label>;
              }
            }
          ]}
          data={data}
          updateData={data => {
            this.setState({ data });
          }}
        />
      </div>
    );
  }
}

export default ShareGroupTopics;
