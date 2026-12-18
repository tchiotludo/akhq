import React from 'react';
import Table from '../../../components/Table';
import { uriShareGroups, uriShareGroupDelete } from '../../../utils/endpoints';
import constants from '../../../utils/constants';
import { calculateShareGroupTopicLag, groupedTopicOffset } from '../../../utils/converters';
import Header from '../../Header';
import SearchBar from '../../../components/SearchBar';
import Pagination from '../../../components/Pagination';
import ConfirmModal from '../../../components/Modal/ConfirmModal';
import { toast } from 'react-toastify';
import 'react-toastify/dist/ReactToastify.css';
import Root from '../../../components/Root';
import { Link } from 'react-router-dom';
import { handlePageChange, getPageNumber } from './../../../utils/pagination';
import { isSameLocation } from '../../../utils/functions';
import { withRouter } from '../../../utils/withRouter';

class ShareGroupList extends Root {
  state = {
    shareGroups: [],
    showDeleteModal: false,
    selectedCluster: '',
    deleteMessage: '',
    groupToDelete: {},
    pageNumber: 1,
    totalPageNumber: 1,
    search: '',
    roles: JSON.parse(sessionStorage.getItem('roles')),
    loading: true
  };

  getSearchAndPageFromLocation = () => {
    const query = new URLSearchParams(this.props.location.search);
    return {
      search: query.get('search') ?? '',
      pageNumber: query.get('page') ? parseInt(query.get('page')) : 1
    };
  };

  navigateWithQuery = (search, pageNumber, replace = false) => {
    const { clusterId } = this.props.params;
    const searchParams = new URLSearchParams();
    searchParams.set('search', search || '');
    searchParams.set('page', pageNumber);

    const pathname = `/ui/${clusterId}/${constants.SHARE_GROUP}`;
    const query = searchParams.toString();

    if (isSameLocation(this.props.location, pathname, query)) {
      // Re-submitting the same query would not change the URL: refresh the list in place.
      this.cancelAxiosRequests();
      this.renewCancelToken();
      this.getShareGroups();
      return;
    }

    this.props.router.navigate(
      {
        pathname,
        search: query
      },
      { replace }
    );
  };

  syncStateFromLocation = callback => {
    const { clusterId } = this.props.params;
    const { search, pageNumber } = this.getSearchAndPageFromLocation();

    this.setState(
      {
        selectedCluster: clusterId,
        search,
        pageNumber
      },
      callback
    );
  };

  componentDidMount() {
    this.syncStateFromLocation(() => {
      this.getShareGroups();
    });
  }

  componentDidUpdate(prevProps) {
    const pathnameChanged = this.props.location.pathname !== prevProps.location.pathname;
    const searchChanged = this.props.location.search !== prevProps.location.search;

    if (pathnameChanged || searchChanged) {
      this.cancelAxiosRequests();
      this.renewCancelToken();

      this.syncStateFromLocation(() => {
        this.getShareGroups();
      });
    }
  }

  handleSearch = data => {
    const nextSearch = data.searchData.search || '';
    this.navigateWithQuery(nextSearch, 1, false);
  };

  handlePageChangeSubmission = (value, replaceInNavigation) => {
    let pageNumber = getPageNumber(value, this.state.totalPageNumber);
    this.navigateWithQuery(this.state.search, pageNumber, replaceInNavigation);
  };

  async getShareGroups() {
    const { selectedCluster, pageNumber, search } = this.state;
    this.setState({ loading: true });

    let response = await this.getApi(uriShareGroups(selectedCluster, search, pageNumber));
    response = response.data;
    if (response.results) {
      this.handleShareGroups(response.results);
      this.setState({ selectedCluster, totalPageNumber: response.page });
    } else {
      this.setState({ selectedCluster, shareGroups: [], totalPageNumber: 1, loading: false });
    }
  }

  handleShareGroups(shareGroups) {
    const tableShareGroups = shareGroups.map(shareGroup => ({
      id: shareGroup.id,
      state: shareGroup.state,
      coordinator: shareGroup.coordinator.id,
      members: shareGroup.members ? shareGroup.members.length : 0,
      topics: shareGroup.offsets ? groupedTopicOffset(shareGroup.offsets) : {}
    }));

    this.setState({ shareGroups: tableShareGroups, loading: false });
  }

  handleState(state) {
    const className = state.toUpperCase() === 'STABLE' ? 'badge bg-success' : 'badge bg-warning';

    return <span className={className}>{state}</span>;
  }

  handleCoordinator(coordinator) {
    return <span className="badge bg-primary"> {coordinator}</span>;
  }

  handleTopics(group, groupedTopicOffset) {
    const noPropagation = e => e.stopPropagation();
    return Object.keys(groupedTopicOffset).map(topicId => {
      const lag = calculateShareGroupTopicLag(groupedTopicOffset[topicId], topicId);

      return (
        <Link
          to={`/ui/${this.state.selectedCluster}/topic/${topicId}`}
          key={group + '-' + topicId}
          className="btn btn-secondary btn-theme-secondary btn-sm mb-1 me-1"
          onClick={noPropagation}
        >
          {topicId}{' '}
          <div className="badge badge-theme-secondary">
            Lag: {lag !== null ? Number(lag).toLocaleString() : '-'}
          </div>
        </Link>
      );
    });
  }

  handleOnDelete(group) {
    this.setState({ groupToDelete: group }, () => {
      this.showDeleteModal(
        <React.Fragment>
          Do you want to delete share group: {<code>{group.id}</code>} ?
        </React.Fragment>
      );
    });
  }

  showDeleteModal = deleteMessage => {
    this.setState({ showDeleteModal: true, deleteMessage });
  };

  closeDeleteModal = () => {
    this.setState({ showDeleteModal: false, deleteMessage: '' });
  };

  deleteShareGroup = () => {
    const { selectedCluster, groupToDelete } = this.state;

    return this.removeApi(uriShareGroupDelete(selectedCluster, groupToDelete.id))
      .then(() => {
        toast.success(`Share Group '${groupToDelete.id}' is deleted`);
        this.setState({ showDeleteModal: false, groupToDelete: {} }, () => this.getShareGroups());
      })
      .catch(() => {
        this.setState({ showDeleteModal: false, groupToDelete: {} });
      });
  };

  render() {
    const { selectedCluster, search, pageNumber, totalPageNumber, loading } = this.state;
    const roles = this.state.roles || {};

    return (
      <div>
        <Header title="Share Groups" />
        <nav className="navbar navbar-expand-lg navbar-light bg-light me-auto khq-data-filter khq-sticky khq-nav">
          <SearchBar
            showSearch={true}
            search={search}
            showPagination={true}
            pagination={pageNumber}
            showTopicListView={false}
            doSubmit={this.handleSearch}
          />

          <Pagination
            pageNumber={pageNumber}
            totalPageNumber={totalPageNumber}
            onChange={handlePageChange}
            onSubmit={value => this.handlePageChangeSubmission(value, false)}
          />
        </nav>

        <Table
          loading={loading}
          columns={[
            {
              id: 'id',
              accessor: 'id',
              colName: 'Id'
            },
            {
              id: 'state',
              accessor: 'state',
              colName: 'State',
              cell: obj => {
                return this.handleState(obj.state);
              }
            },
            {
              id: 'coordinator',
              accessor: 'coordinator',
              colName: 'Coordinator',
              cell: obj => {
                return this.handleCoordinator(obj.coordinator);
              }
            },
            {
              id: 'members',
              accessor: 'members',
              colName: 'Members'
            },
            {
              id: 'topics',
              accessor: 'topics',
              colName: 'Topics',
              cell: obj => {
                if (obj.topics) {
                  return this.handleTopics(obj.id, obj.topics);
                }
              }
            }
          ]}
          data={this.state.shareGroups}
          updateData={data => {
            this.setState({ shareGroups: data });
          }}
          noContent={
            'No share group available. Share groups need Kafka 4.2 or later, or share groups enabled on the broker.'
          }
          onDelete={group => {
            this.handleOnDelete(group);
          }}
          detailsHref={id =>
            `/ui/${selectedCluster}/${constants.SHARE_GROUP}/${encodeURIComponent(id)}`
          }
          actions={
            roles.CONSUMER_GROUP && roles.CONSUMER_GROUP.includes('DELETE')
              ? [constants.TABLE_DELETE, constants.TABLE_DETAILS]
              : [constants.TABLE_DETAILS]
          }
        />

        <ConfirmModal
          show={this.state.showDeleteModal}
          handleCancel={this.closeDeleteModal}
          handleConfirm={this.deleteShareGroup}
          message={this.state.deleteMessage}
        />
      </div>
    );
  }
}
export { ShareGroupList };
export default withRouter(ShareGroupList);
