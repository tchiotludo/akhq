import { uriUIOptions } from './endpoints';
import { getUIOptions, setUIOptions } from './localstorage';
import { get } from './api';

export const getSelectedTab = (props, tabs) => {
  const url = props.location.pathname.split('/');
  const selectedTab = props.location.pathname.split('/')[url.length - 1];
  return tabs.includes(selectedTab) ? selectedTab : tabs[0];
};

export async function getClusterUIOptions(clusterId) {
  const uiOptions = getUIOptions(clusterId);
  if (!uiOptions && clusterId) {
    try {
      const resOptions = await get(uriUIOptions(clusterId));
      setUIOptions(clusterId, resOptions.data);
      return resOptions.data;
    } catch (err) {
      console.error('Error:', err);
      return {};
    }
  } else {
    return uiOptions;
  }
}

export const capitalizeTxt = text => {
  return text.charAt(0).toUpperCase() + text.slice(1);
};

// Checks whether navigating to the given pathname/search would keep the current URL untouched.
// Submitting unchanged filters would otherwise be a navigation no-op, leaving the page without
// any refresh: callers use this to reload data in place instead.
export const isSameLocation = (location, pathname, search) => {
  const normalizedSearch = search ? (search.startsWith('?') ? search : `?${search}`) : '';
  return location.pathname === pathname && location.search === normalizedSearch;
};

// Pages the home redirect can open, by order of preference.
const HOME_PAGES = {
  TOPIC: 'topic',
  NODE: 'node',
  CONSUMER_GROUP: 'group',
  ACL: 'acls',
  SCHEMA: 'schema'
};

export function getHomePath(clusterId, roles) {
  const resource = Object.keys(HOME_PAGES).find(
    resource => roles && roles[resource] && roles[resource].includes('READ')
  );
  if (resource) return `/ui/${clusterId}/${HOME_PAGES[resource]}`;
  else if (roles && Object.keys(roles).length > 0) return `/ui/${clusterId}/topic`;
  else return '/ui/login';
}

// Same check as the backend: one of the patterns has to match the whole cluster name.
const matchesCluster = (role, clusterId) =>
  (role.clusters || []).some(pattern => {
    try {
      return new RegExp(`^(?:${pattern})$`).test(clusterId);
    } catch (e) {
      // Java regex without a JavaScript equivalent
      return false;
    }
  });

// Returns the first cluster where the user is allowed to open the page picked by getHomePath.
// Expects the roles as returned by the API, since organizeRoles drops their clusters.
export function getHomeCluster(clusters, roles) {
  const canRead = (role, resource) =>
    role.resources.includes(resource) && role.actions.includes('READ');
  const resource = Object.keys(HOME_PAGES).find(resource =>
    roles.some(role => canRead(role, resource))
  );
  const homeRoles = resource ? roles.filter(role => canRead(role, resource)) : roles;

  return (
    clusters.find(cluster => homeRoles.some(role => matchesCluster(role, cluster.id))) ||
    clusters[0]
  );
}

export default {
  getSelectedTab,
  getClusterUIOptions,
  capitalizeTxt,
  isSameLocation,
  getHomePath,
  getHomeCluster
};
