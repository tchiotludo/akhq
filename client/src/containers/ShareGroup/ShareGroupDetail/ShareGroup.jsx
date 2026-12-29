import React from 'react';
import PropTypes from 'prop-types';
import Header from '../../Header';
import ShareGroupTopics from './ShareGroupTopics/ShareGroupTopics';
import ConsumerGroupMembers from '../../ConsumerGroup/ConsumerGroupDetail/ConsumerGroupMembers/ConsumerGroupMembers';
import ConsumerGroupAcls from '../../ConsumerGroup/ConsumerGroupDetail/ConsumerGroupAcls/ConsumerGroupAcls';
import { Link } from 'react-router-dom';
import constants from '../../../utils/constants';
import { uriShareGroupAcls, uriShareGroupMembers } from '../../../utils/endpoints';
import { getSelectedTab } from '../../../utils/functions';
import Root from '../../../components/Root';
import { withRouter } from '../../../utils/withRouter';

class ShareGroup extends Root {
  state = {
    clusterId: this.props.params.clusterId,
    shareGroupId: this.props.params.shareGroupId,
    selectedTab: 'topics',
    roles: JSON.parse(sessionStorage.getItem('roles'))
  };

  tabs = ['topics', 'members', 'acls'];

  componentDidMount() {
    const { clusterId, shareGroupId } = this.props.params;
    const tabSelected = getSelectedTab(this.props, this.tabs);
    this.setState(
      {
        selectedTab: tabSelected ? tabSelected : 'topics'
      },
      () => {
        this.props.router.navigate(
          {
            pathname: `/ui/${clusterId}/${constants.SHARE_GROUP}/${encodeURIComponent(shareGroupId)}/${this.state.selectedTab}`
          },
          { replace: true }
        );
      }
    );
  }

  componentDidUpdate(prevProps) {
    if (this.props.location.pathname !== prevProps.location.pathname) {
      const tabSelected = getSelectedTab(this.props, this.tabs);
      this.setState({ selectedTab: tabSelected });
    }
  }

  tabClassName = tab => {
    const { selectedTab } = this.state;
    return selectedTab === tab ? 'nav-link active' : 'nav-link';
  };

  renderSelectedTab() {
    const { selectedTab } = this.state;
    const { clusterId, shareGroupId } = this.props.params;
    switch (selectedTab) {
      case 'members':
        return (
          <ConsumerGroupMembers
            clusterId={clusterId}
            consumerGroupId={shareGroupId}
            membersUri={uriShareGroupMembers(clusterId, shareGroupId)}
          />
        );
      case 'acls':
        return (
          <ConsumerGroupAcls
            clusterId={clusterId}
            consumerGroupId={shareGroupId}
            aclsUri={uriShareGroupAcls(clusterId, shareGroupId)}
          />
        );
      case 'topics':
      default:
        return <ShareGroupTopics clusterId={clusterId} shareGroupId={shareGroupId} />;
    }
  }

  render() {
    const { clusterId, shareGroupId } = this.state;
    const roles = this.state.roles || {};
    const basePath = `/ui/${clusterId}/${constants.SHARE_GROUP}/${encodeURIComponent(shareGroupId)}`;

    return (
      <div>
        <Header title={`Share Group: ${shareGroupId}`} />
        <div className="tabs-container">
          <ul className="nav nav-tabs" role="tablist">
            <li className="nav-item">
              <Link to={`${basePath}/topics`} className={this.tabClassName('topics')}>
                Topics
              </Link>
            </li>
            <li className="nav-item">
              <Link to={`${basePath}/members`} className={this.tabClassName('members')}>
                Members
              </Link>
            </li>
            {roles.ACL && roles.ACL.includes('READ') && (
              <li className="nav-item">
                <Link to={`${basePath}/acls`} className={this.tabClassName('acls')}>
                  ACLS
                </Link>
              </li>
            )}
          </ul>

          <div className="tab-content">
            <div className="tab-pane active" role="tabpanel">
              {this.renderSelectedTab()}
            </div>
          </div>
        </div>
        {roles.CONSUMER_GROUP &&
          (roles.CONSUMER_GROUP.includes('DELETE_OFFSET') ||
            roles.CONSUMER_GROUP.includes('UPDATE_OFFSET')) && (
            <aside>
              <li className="aside-button">
                {roles.CONSUMER_GROUP.includes('DELETE_OFFSET') && (
                  <Link to={`${basePath}/offsetsdelete`} className="btn btn-secondary me-2">
                    Delete Offsets
                  </Link>
                )}
                {roles.CONSUMER_GROUP.includes('UPDATE_OFFSET') && (
                  <Link to={`${basePath}/offsets`} className="btn btn-primary">
                    Update Offsets
                  </Link>
                )}
              </li>
            </aside>
          )}
      </div>
    );
  }
}

ShareGroup.propTypes = {
  location: PropTypes.object,
  clusters: PropTypes.array,
  children: PropTypes.any
};

export { ShareGroup };
export default withRouter(ShareGroup);
