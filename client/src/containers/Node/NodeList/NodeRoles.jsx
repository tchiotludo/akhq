import React from 'react';
import PropTypes from 'prop-types';

// Badges describe positive discovery results, not the configured process.roles.
export function NodeRoles({ broker, controller }) {
  return (
    <span className="d-inline-flex flex-wrap align-items-center gap-1">
      {broker && <span className="badge text-bg-info">Broker</span>}
      {controller && <span className="badge text-bg-secondary">Controller</span>}
      {broker === undefined && (
        <span className="small text-body-secondary">Broker role unknown</span>
      )}
      {controller === undefined && (
        <span className="small text-body-secondary">Controller role unknown</span>
      )}
    </span>
  );
}

NodeRoles.propTypes = { broker: PropTypes.bool, controller: PropTypes.bool };
