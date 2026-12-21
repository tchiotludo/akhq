import React from 'react';
import Header from '../../Header';
import Table from '../../../components/Table';
import * as constants from '../../../utils/constants';
import { uriNodes, uriNodePartitions, uriNodeQuorum } from '../../../utils/endpoints';
import Root from '../../../components/Root';
import { withRouter } from '../../../utils/withRouter';
import MetadataQuorum from './MetadataQuorum';
import { NodeRoles } from './NodeRoles';
import { withTranslation } from 'react-i18next';

export class NodesList extends Root {
  requestGeneration = 0;

  state = {
    data: [],
    selectedCluster: '',
    loading: true,
    quorum: null,
    quorumLoading: true,
    nodeError: false,
    zkControllerId: null
  };

  componentDidMount() {
    this.getNodes();
  }

  componentDidUpdate(prevProps) {
    if (prevProps.params.clusterId !== this.props.params.clusterId) this.getNodes();
  }

  componentWillUnmount() {
    this.requestGeneration += 1;
    super.componentWillUnmount();
  }

  async getNodes() {
    const { clusterId } = this.props.params;
    const generation = ++this.requestGeneration;
    this.setState({
      selectedCluster: clusterId,
      data: [],
      quorum: null,
      loading: true,
      quorumLoading: true,
      nodeError: false,
      zkControllerId: null
    });

    // Quorum failures must not hide the broker list or its details links.
    const quorumRequest = this.getApi(uriNodeQuorum(clusterId))
      .then(result => {
        if (generation === this.requestGeneration)
          this.setState({ quorum: result.data, quorumLoading: false });
      })
      .catch(() => {
        if (generation === this.requestGeneration)
          this.setState({ quorum: { status: 'UNAVAILABLE' }, quorumLoading: false });
      });
    const nodesRequest = this.getApi(uriNodes(clusterId))
      .then(result => {
        if (generation === this.requestGeneration) return this.handleData(result.data, generation);
      })
      .catch(() => {
        if (generation === this.requestGeneration)
          this.setState({ loading: false, nodeError: true });
      });
    await Promise.all([quorumRequest, nodesRequest]);
  }

  async handleData(nodes, generation = this.requestGeneration) {
    const { clusterId } = this.props.params;
    let tableNodes = {};
    const setState = () => {
      if (generation === this.requestGeneration)
        this.setState({
          data: Object.values(tableNodes),
          loading: false,
          zkControllerId: nodes.controller?.id ?? null
        });
    };

    nodes.nodes.forEach(node => {
      tableNodes[node.id] = {
        id: node.id,
        host: `${node.host}:${node.port}`,
        rack: node.rack || '',
        partition: undefined
      };
    });

    setState();

    await this.getApi(uriNodePartitions(clusterId))
      .then(value => {
        Object.values(tableNodes).forEach(node => {
          node.partition = '0 (0.00%)';
        });
        for (let node of value.data) {
          const topicNode = tableNodes[node.id];
          if (!topicNode) continue;
          topicNode.partition =
            node.totalPartitions > 0
              ? node.countLeader +
                ' (' +
                ((node.countLeader / node.totalPartitions) * 100).toFixed(2) +
                '%)'
              : '0 (0.00%)';
        }

        setState();
      })
      .catch(() => {
        // Partition statistics are optional; keep the broker and quorum information visible.
        Object.values(tableNodes).forEach(node => {
          node.partition = null;
        });
        setState();
      });

    return Object.values(tableNodes);
  }

  render() {
    const { t } = this.props;
    const { data, selectedCluster, loading, quorum, quorumLoading, nodeError, zkControllerId } =
      this.state;
    const brokerIds = loading || nodeError ? null : new Set(data.map(node => node.id));
    // On ZooKeeper clusters the broker-reported controller is the real one; on KRaft it is
    // an arbitrary broker, so only quorum voters count as controllers.
    const controllerIds =
      quorum?.status === 'AVAILABLE'
        ? new Set(quorum.voters.map(voter => voter.id))
        : quorum?.status === 'UNSUPPORTED'
          ? new Set(zkControllerId === null ? [] : [zkControllerId])
          : null;
    return (
      <div>
        <Header title={t('Nodes')} />
        {nodeError && <p role="alert">{t('Broker information could not be loaded.')}</p>}
        <h2>{t('Brokers')}</h2>
        <Table
          loading={loading}
          columns={[
            {
              id: 'id',
              accessor: 'id',
              colName: t('Id'),
              type: 'text',
              sortable: true,
              cell: (obj, col) => obj[col.accessor] ?? ''
            },
            {
              id: 'roles',
              colName: t('Observed roles'),
              type: 'text',
              sortable: false,
              cell: obj => <NodeRoles broker={true} controller={controllerIds?.has(obj.id)} />
            },
            {
              id: 'host',
              accessor: 'host',
              colName: t('Broker endpoint'),
              type: 'text',
              sortable: true
            },
            {
              id: 'partition',
              accessor: 'partition',
              colName: t('Partition leaders (% of total)'),
              type: 'text',
              sortable: false,
              cell: obj =>
                obj.partition === undefined
                  ? undefined
                  : obj.partition === null
                    ? t('Unavailable')
                    : obj.partition
            },
            {
              id: 'rack',
              accessor: 'rack',
              colName: t('Rack'),
              type: 'text',
              sortable: true
            }
          ]}
          data={data}
          updateData={data => {
            this.setState({ data });
          }}
          actions={[constants.TABLE_DETAILS]}
          detailsHref={id => `/ui/${selectedCluster}/node/${id}`}
        />
        <MetadataQuorum quorum={quorum} loading={quorumLoading} brokerIds={brokerIds} />
      </div>
    );
  }
}

export default withRouter(withTranslation()(NodesList));
