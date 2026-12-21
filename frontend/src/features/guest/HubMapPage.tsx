import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { PATHS } from '../../app/paths';
import { useBookableCounts, useHubs } from '../../backend/queries';
import type { Hub } from '../../backend/types';
import LoadError from '../../components/ui/LoadError';
import { EmptyState, Icon, Skeleton } from '../../components/ui/ui';
import HubMap, { type HubMapItem } from '../map/HubMap';
import './guest.css';

// The stations on a schematic map, with the bikes to book and the free slots (RIA-1150). The same
// information is a list below it (or beside it on wide screens), for screen readers and quick
// picking. Each entry opens the bikes of that hub on the guest's home.
export default function HubMapPage() {
  const { t } = useTranslation('guest');
  const hubs = useHubs();
  const list = hubs.data ?? [];
  const bikes = useBookableCounts(list.map((hub) => hub.id));

  const bikesText = (count: number | undefined) =>
    count === undefined ? t('map.bikesUnknown') : t('map.bikes', { count });
  const items: HubMapItem[] = list.map((hub: Hub) => {
    const count = bikes.get(hub.id);
    const short =
      count === undefined
        ? t('map.short', { bikes: '?', slots: hub.freeSlots })
        : t('map.short', { count, bikes: count, slots: hub.freeSlots });
    return {
      id: hub.id,
      latitude: hub.latitude,
      longitude: hub.longitude,
      to: PATHS.guestHub(hub.id),
      tone: hub.freeSlots === 0 ? 'full' : count === 0 ? 'low' : 'ok',
      label: t('map.item', { name: hub.name, short }),
      content: (
        <>
          <span className="hubmap-text">{hub.name}</span>{' '}
          <span className="hubmap-meta">{short}</span>
        </>
      ),
    };
  });

  return (
    <div className="map-page">
      <header className="map-page-head">
        <h1 className="guest-title display">{t('map.title')}</h1>
        <p className="route-intro">{t('map.intro')}</p>
      </header>
      {hubs.isError && (
        <LoadError message={t('map.loadError')} onRetry={() => void hubs.refetch()} />
      )}
      {hubs.isPending && <Skeleton width="100%" height={260} radius={16} />}
      {hubs.isSuccess && list.length === 0 && (
        <EmptyState title={t('map.emptyTitle')}>{t('map.emptyBody')}</EmptyState>
      )}
      {items.length > 0 && (
        <div className="map-canvas">
          <HubMap items={items} label={t('map.mapLabel')} />
        </div>
      )}
      {items.length > 0 && (
        <ul className="history sq map-station-list" aria-label={t('map.listLabel')}>
          {list.map((hub) => {
            const count = bikes.get(hub.id);
            const status = hub.freeSlots === 0 ? 'full' : count === 0 ? 'low' : 'ok';
            return (
              <li key={hub.id}>
                <Link
                  to={PATHS.guestHub(hub.id)}
                  viewTransition
                  className="history-row history-link"
                >
                  <span className="history-main">
                    <span className="map-station-head">
                      <span className="history-title">{hub.name}</span>
                      <span className="map-station-kind">{t(`map.kind.${hub.kind}`)}</span>
                    </span>
                    <span className="map-station-stats">
                      <span className={`map-stat-dot map-stat-dot-${status}`} aria-hidden="true" />
                      <span className="history-sub num">{bikesText(count)}</span>
                      <span className="map-stat-sep" aria-hidden="true">
                        ·
                      </span>
                      <span className="history-sub num">
                        {t('map.slots', { count: hub.freeSlots })}
                      </span>
                    </span>
                  </span>
                  <Icon name="chevron" size={18} />
                </Link>
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}
