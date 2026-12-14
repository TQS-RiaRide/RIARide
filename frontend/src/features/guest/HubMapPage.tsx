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
// information is a list below it, for screen readers and small screens. Each entry opens the bikes
// of that hub on the guest's home.
export default function HubMapPage() {
  const { t } = useTranslation('guest');
  const hubs = useHubs();
  const list = hubs.data ?? [];
  const bikes = useBookableCounts(list.map((hub) => hub.id));

  const bikesText = (count: number | undefined) =>
    count === undefined ? t('map.bikesUnknown') : t('map.bikes', { count });
  const items: HubMapItem[] = list.map((hub: Hub) => {
    const count = bikes.get(hub.id);
    const slots = t('map.slots', { count: hub.freeSlots });
    return {
      id: hub.id,
      latitude: hub.latitude,
      longitude: hub.longitude,
      to: PATHS.guestHub(hub.id),
      tone: hub.freeSlots === 0 ? 'full' : count === 0 ? 'low' : 'ok',
      label: t('map.item', { name: hub.name, bikes: bikesText(count), slots }),
      content: (
        <span className="hubmap-text">
          {hub.name}
          <br />
          {t('map.short', { bikes: count ?? '?', slots: hub.freeSlots })}
        </span>
      ),
    };
  });

  return (
    <div className="trips-page">
      <h1 className="guest-title display">{t('map.title')}</h1>
      <p className="route-intro">{t('map.intro')}</p>
      {hubs.isError && (
        <LoadError message={t('map.loadError')} onRetry={() => void hubs.refetch()} />
      )}
      {hubs.isPending && <Skeleton width="100%" height={220} radius={16} />}
      {items.length > 0 && <HubMap items={items} label={t('map.mapLabel')} />}
      {hubs.isSuccess && list.length === 0 && (
        <EmptyState title={t('map.emptyTitle')}>{t('map.emptyBody')}</EmptyState>
      )}
      {items.length > 0 && (
        <ul className="history sq" aria-label={t('map.listLabel')}>
          {list.map((hub) => (
            <li key={hub.id}>
              <Link to={PATHS.guestHub(hub.id)} viewTransition className="history-row history-link">
                <span className="history-main">
                  <span className="history-title">{hub.name}</span>
                  <span className="history-sub">{t(`map.kind.${hub.kind}`)}</span>
                  <span className="history-sub">{bikesText(bikes.get(hub.id))}</span>
                  <span className="history-sub">{t('map.slots', { count: hub.freeSlots })}</span>
                </span>
                <Icon name="chevron" size={18} />
              </Link>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
