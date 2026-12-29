---
title: "Authentifications"
---

* `akhq.security.default-group`: Default group for all the user even unlogged user.
  By default, the default group is `admin` and allow you all read / write access on the whole app.

By default, security & roles is disabled and anonymous user have full access, i.e. `micronaut.security.enabled: false`.
To enable security & roles set `micronaut.security.enabled: true` and configure desired type of authentication (basic auth, LDAP, etc.).

If you need a read-only application, simply add this to your configuration files :
```yaml
akhq:
  security:
    default-group: reader
```

## Hide the AKHQ version

* `akhq.security.expose-version`: Expose the AKHQ version in the `/api/auths` response and in the UI sidebar (default: `true`).

`/api/auths` is called by the login page, so it is reachable without authentication. To stop disclosing the version, set:
```yaml
akhq:
  security:
    expose-version: false
```

It can also be set with the environment variable `AKHQ_SECURITY_EXPOSE_VERSION=false`.

This only reduces the information available to an attacker, it doesn't replace upgrading AKHQ. The monitoring endpoint
`/info` (port `28081`) is not affected by this option: keep this port private, or disable the endpoint with `endpoints.info.enabled: false`.
