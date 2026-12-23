import { describe, expect, it } from 'vitest';
import { getHomeCluster, getHomePath } from './functions';

const clusters = [{ id: 'dev' }, { id: 'prod-eu' }, { id: 'prod-us' }];
const role = (resources, clusters, actions = ['READ']) => ({ resources, actions, clusters });

describe('getHomePath()', () => {
  it('picks the first readable page', () => {
    expect(getHomePath('dev', { NODE: ['READ'], TOPIC: ['READ'] })).toBe('/ui/dev/topic');
    expect(getHomePath('dev', { TOPIC: ['CREATE'], NODE: ['READ'] })).toBe('/ui/dev/node');
    expect(getHomePath('dev', { SCHEMA: ['READ'], ACL: ['READ'] })).toBe('/ui/dev/acls');
  });

  it('falls back to topics, or to login without any role', () => {
    expect(getHomePath('dev', { CONNECTOR: ['READ'] })).toBe('/ui/dev/topic');
    expect(getHomePath('dev', {})).toBe('/ui/login');
    expect(getHomePath('dev', null)).toBe('/ui/login');
  });
});

describe('getHomeCluster()', () => {
  it('skips clusters where the home page is not readable', () => {
    const roles = [
      role(['SCHEMA'], ['.*']),
      role(['TOPIC'], ['dev'], ['CREATE']),
      role(['TOPIC'], ['prod-us', 'prod-eu'])
    ];

    expect(getHomeCluster(clusters, roles).id).toBe('prod-eu');
  });

  it('matches the whole cluster name', () => {
    expect(getHomeCluster(clusters, [role(['TOPIC'], ['prod', 'us|prod-us'])]).id).toBe('prod-us');
  });

  it('uses any role when none of them has a home page', () => {
    expect(getHomeCluster(clusters, [role(['CONNECTOR'], ['prod-.*'])]).id).toBe('prod-eu');
  });

  it('ignores patterns JavaScript cannot compile', () => {
    const roles = [role(['TOPIC'], ['prod-e++u', 'prod-us'])];

    expect(getHomeCluster(clusters, roles).id).toBe('prod-us');
  });

  it('defaults to the first cluster', () => {
    expect(getHomeCluster(clusters, []).id).toBe('dev');
    expect(getHomeCluster(clusters, [role(['TOPIC'], undefined)]).id).toBe('dev');
  });
});
