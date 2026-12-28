import { beforeEach, describe, expect, it } from 'vitest';
import { AkhqRoutes } from './AkhqRoutes';

const setAuths = data => new AkhqRoutes({})._setAuths({ status: 200, data });

describe('AkhqRoutes', () => {
  beforeEach(() => sessionStorage.clear());

  it('stores the version returned by the API', () => {
    setAuths({ loginEnabled: true, version: '1.2.3' });

    expect(sessionStorage.getItem('version')).toBe('1.2.3');
  });

  it('removes a previously stored version when the API does not return it', () => {
    sessionStorage.setItem('version', '1.2.3');

    setAuths({ loginEnabled: true });

    expect(sessionStorage.getItem('version')).toBeNull();
    expect(JSON.parse(sessionStorage.getItem('auths'))).toEqual({ loginEnabled: true });
  });
});
