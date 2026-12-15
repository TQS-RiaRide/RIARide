import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import type { DashboardHub, Hub, OccupancyLevel } from '../../backend/types';
import { EmptyState, Panel, Skeleton } from '../../components/ui/ui';
import HubOccupancyMap from './HubOccupancyMap';
import { suggestRedistribution } from './occupancy';

const CLASS: Record<OccupancyLevel, 'full' | 'low' | 'ok'> = {
  FULL: 'full',
  ALMOST_EMPTY: 'low',
  NORMAL: 'ok',
};

interface HubOccupancyProps {
  hubs: DashboardHub[] | undefined;
  /** Where the hubs are, for the map. */
  positions?: Hub[];
  loading: boolean;
  selectedHubId: string | null;
  onSelect: (hubId: string | null) => void;
  onRegisterHub: () => void;
  /** Shown when the hubs could not be loaded (RIA-1138). */
  error?: ReactNode;
}

// How full each hub is, and which bikes to move (RIA-120). A row filters the
// bike table to that hub.
export default function HubOccupancy({
  hubs,
  positions = [],
  loading,
  selectedHubId,
  onSelect,
  onRegisterHub,
  error,
}: HubOccupancyProps) {
  const { t } = useTranslation('fleet');
  const suggestion = hubs ? suggestRedistribution(hubs) : null;

  return (
    <Panel title={t('hubs.title')} titleId="hubs-title">
      {hubs && hubs.length > 0 && positions.length > 0 && (
        <div className="occupancy-map">
          <HubOccupancyMap
            hubs={hubs}
            positions={positions}
            selectedHubId={selectedHubId}
            onSelect={onSelect}
          />
        </div>
      )}
      {error}
      <ul className="occupancy" aria-busy={loading}>
        {loading &&
          [0, 1, 2, 3].map((i) => (
            <li key={i} className="occupancy-row" aria-hidden="true">
              <Skeleton width={110} height={12} />
              <Skeleton width="100%" height={10} radius={5} />
              <Skeleton width={40} height={12} />
            </li>
          ))}
        {hubs?.map((hub) => {
          const level = CLASS[hub.occupancy];
          const pct = hub.capacity > 0 ? Math.min(hub.dockedBikes / hub.capacity, 1) : 0;
          const selected = hub.id === selectedHubId;
          return (
            <li key={hub.id}>
              <button
                type="button"
                className={`occupancy-row occupancy-${level} ${selected ? 'is-selected' : ''}`}
                aria-pressed={selected}
                onClick={() => onSelect(selected ? null : hub.id)}
              >
                <span className="occupancy-name">
                  {hub.name}
                  {level !== 'ok' && (
                    <span className="occupancy-flag">{t(`hubs.level.${level}`)}</span>
                  )}
                </span>
                <span className="occupancy-track" aria-hidden="true">
                  <span className="occupancy-fill" style={{ transform: `scaleX(${pct})` }} />
                </span>
                <span
                  className="num occupancy-count"
                  aria-label={t('hubs.countLabel', {
                    docked: hub.dockedBikes,
                    capacity: hub.capacity,
                  })}
                >
                  {hub.dockedBikes}/{hub.capacity}
                </span>
              </button>
            </li>
          );
        })}
      </ul>
      {!error && hubs && hubs.length === 0 && (
        <EmptyState
          tone="note"
          title={t('hubs.emptyTitle')}
          action={
            <button type="button" className="btn btn-secondary btn-md sq" onClick={onRegisterHub}>
              {t('actions.registerHub')}
            </button>
          }
        >
          {t('hubs.emptyBody')}
        </EmptyState>
      )}
      {suggestion && (
        <p className="occupancy-tip">
          {t('hubs.suggestion', {
            count: suggestion.bikes,
            from: suggestion.from.name,
            to: suggestion.to.name,
          })}
        </p>
      )}
    </Panel>
  );
}
