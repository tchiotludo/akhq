import React from 'react';
import PropTypes from 'prop-types';
import { useTranslation } from 'react-i18next';

// Badges describe positive discovery results, not the configured process.roles.
export function NodeRoles({ broker, controller }) {
  const { t } = useTranslation();

  return (
    <span className="d-inline-flex flex-wrap align-items-center gap-1">
      {broker && <span className="badge text-bg-info">{t('Broker')}</span>}
      {controller && <span className="badge text-bg-secondary">{t('Controller')}</span>}
      {broker === undefined && (
        <span className="small text-body-secondary">{t('Broker role unknown')}</span>
      )}
      {controller === undefined && (
        <span className="small text-body-secondary">{t('Controller role unknown')}</span>
      )}
    </span>
  );
}

NodeRoles.propTypes = { broker: PropTypes.bool, controller: PropTypes.bool };
