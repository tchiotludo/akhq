import React from 'react';
import Header from '../../../Header/Header';
import { uriShareGroup, uriShareGroupDeleteOffsets } from '../../../../utils/endpoints';
import 'react-toastify/dist/ReactToastify.css';
import Root from '../../../../components/Root';
import Table from '../../../../components/Table';
import constants from '../../../../utils/constants';
import ConfirmModal from '../../../../components/Modal/ConfirmModal';
import { toast } from 'react-toastify';
import { withRouter } from '../../../../utils/withRouter';

class ShareGroupOffsetDelete extends Root {
  state = {
    clusterId: '',
    shareGroupId: '',
    hasMembers: false,
    topicIds: [],
    deleteAllOffsetsForTopic: '',
    showDeleteModal: false,
    deleteMessage: ''
  };

  componentDidMount() {
    const { clusterId, shareGroupId } = this.props.params;

    this.setState({ clusterId, shareGroupId }, () => {
      this.getTopics();
    });
  }

  async getTopics() {
    const { clusterId, shareGroupId } = this.state;

    const response = await this.getApi(uriShareGroup(clusterId, shareGroupId));
    const topics = (response.data && response.data.topics) || [];

    this.setState({
      hasMembers: ((response.data && response.data.members) || []).length > 0,
      topicIds: topics.map(topic => ({ topic }))
    });
  }

  showDeleteModal = deleteMessage => {
    this.setState({ showDeleteModal: true, deleteMessage });
  };

  closeDeleteModal = () => {
    this.setState({ showDeleteModal: false, deleteMessage: '', deleteAllOffsetsForTopic: '' });
  };

  deleteOffsets = () => {
    const { clusterId, shareGroupId, deleteAllOffsetsForTopic } = this.state;
    return this.removeApi(
      uriShareGroupDeleteOffsets(clusterId, shareGroupId, deleteAllOffsetsForTopic)
    )
      .then(() => {
        toast.success(
          `Offsets for topic '${deleteAllOffsetsForTopic}' and share group '${shareGroupId}' are deleted`
        );
        this.closeDeleteModal();
        this.getTopics();
      })
      .catch(() => {
        this.closeDeleteModal();
      });
  };

  handleOnDelete(topicId) {
    this.setState({ deleteAllOffsetsForTopic: topicId }, () => {
      this.showDeleteModal(
        <React.Fragment>
          Do you want to delete all offsets of topic: {<code>{topicId}</code>} ?
        </React.Fragment>
      );
    });
  }

  render() {
    const { shareGroupId, hasMembers } = this.state;

    return (
      <div>
        <div>
          <Header title={`Delete offsets: ${shareGroupId}`} />
        </div>
        {hasMembers && (
          <div className="alert alert-warning" role="alert">
            This share group has active members: Kafka only accepts offset changes once they are
            stopped.
          </div>
        )}
        <div>
          <Table
            columns={[
              {
                id: 'topic',
                accessor: 'topic',
                colName: 'Topic',
                type: 'text',
                sortable: true
              }
            ]}
            data={this.state.topicIds}
            noContent={
              <tr>
                <td colSpan={2}>
                  <div className="alert alert-warning mb-0" role="alert">
                    No offsets found.
                  </div>
                </td>
              </tr>
            }
            onDelete={row => {
              this.handleOnDelete(row.topic);
            }}
            actions={[constants.TABLE_DELETE]}
          />
        </div>
        <ConfirmModal
          show={this.state.showDeleteModal}
          handleCancel={this.closeDeleteModal}
          handleConfirm={this.deleteOffsets}
          message={this.state.deleteMessage}
        />
      </div>
    );
  }
}

export { ShareGroupOffsetDelete };
export default withRouter(ShareGroupOffsetDelete);
