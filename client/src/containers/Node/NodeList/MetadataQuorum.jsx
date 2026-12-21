import React from 'react';
import PropTypes from 'prop-types';
import { useTranslation } from 'react-i18next';
import { NodeRoles } from './NodeRoles';

const statusMessages = {
  UNSUPPORTED: 'Metadata quorum queries are not supported by this cluster.',
  FORBIDDEN: 'The Kafka connection is not authorized to describe the metadata quorum.',
  TIMED_OUT: 'The metadata quorum query timed out. Reload the page to try again.',
  UNAVAILABLE: 'Metadata quorum information could not be loaded. Reload the page to try again.'
};

const isTimestamp = value => typeof value === 'number' && Number.isFinite(value) && value >= 0;

// Relative to the AKHQ fetch time, so the browser clock does not matter.
const caughtUpAgo = (timestamp, fetchedAt) => {
  if (!isTimestamp(timestamp) || !isTimestamp(fetchedAt)) return { key: 'Unknown' };
  const seconds = Math.max(0, Math.round((fetchedAt - timestamp) / 1000));
  if (seconds < 60) return { key: '{{seconds}} s ago', values: { seconds } };
  if (seconds < 3600) {
    return { key: '{{minutes}} min ago', values: { minutes: Math.floor(seconds / 60) } };
  }
  return { key: '{{hours}} h ago', values: { hours: Math.floor(seconds / 3600) } };
};

export default function MetadataQuorum({ quorum, loading, brokerIds }) {
  const { t } = useTranslation();
  // A hidden or inconsistent leader must not make every visible voter look inactive.
  const activeController =
    quorum?.status === 'AVAILABLE'
      ? quorum.voters.find(voter => voter.id === quorum.leaderId)
      : null;
  const voters = quorum?.voters ?? [];
  return (
    <section className="mt-4" aria-label={t('KRaft controllers')}>
      <h2>{t('KRaft controllers')}</h2>
      {loading ? (
        <p role="status">{t('Loading metadata quorum…')}</p>
      ) : quorum?.status !== 'AVAILABLE' ? (
        <p role="status">{t(statusMessages[quorum?.status] || statusMessages.UNAVAILABLE)}</p>
      ) : (
        <>
          <div className="table-responsive">
            <table className="table table-bordered table-striped">
              <thead>
                <tr>
                  {[
                    'Node ID',
                    'Observed roles',
                    'Controller status',
                    'Controller endpoints',
                    'Lag',
                    'Last caught up'
                  ].map(label => (
                    <th key={label} scope="col">
                      {t(label)}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {voters.map(voter => {
                  const caughtUp = caughtUpAgo(voter.lastCaughtUpTimestamp, quorum.fetchedAt);
                  return (
                    <tr key={voter.id}>
                      <td>{voter.id}</td>
                      <td>
                        <NodeRoles broker={brokerIds?.has(voter.id)} controller={true} />
                      </td>
                      <td>
                        <span
                          className={`badge ${activeController?.id === voter.id ? 'text-bg-primary' : 'text-bg-secondary'}`}
                        >
                          {!activeController
                            ? t('Unknown')
                            : activeController.id === voter.id
                              ? t('Active')
                              : t('Not active')}
                        </span>
                      </td>
                      <td>
                        {voter.endpoints.length ? voter.endpoints.join(', ') : t('Not reported')}
                      </td>
                      <td>{voter.lag ?? t('Unknown')}</td>
                      <td>{t(caughtUp.key, caughtUp.values)}</td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
          {voters.length === 0 && <p>{t('No controller voters are visible to this user.')}</p>}
        </>
      )}
    </section>
  );
}

MetadataQuorum.propTypes = {
  loading: PropTypes.bool.isRequired,
  brokerIds: PropTypes.shape({ has: PropTypes.func.isRequired }),
  quorum: PropTypes.shape({
    status: PropTypes.string.isRequired,
    leaderId: PropTypes.number,
    fetchedAt: PropTypes.number,
    voters: PropTypes.arrayOf(
      PropTypes.shape({
        id: PropTypes.number.isRequired,
        leader: PropTypes.bool.isRequired,
        endpoints: PropTypes.arrayOf(PropTypes.string).isRequired,
        lag: PropTypes.number,
        lastCaughtUpTimestamp: PropTypes.number
      })
    )
  })
};
