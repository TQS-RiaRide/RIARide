import { useTranslation } from 'react-i18next';
import { Link, useParams } from 'react-router';
import { PATHS } from '../../app/paths';
import { isProblem } from '../../backend/problem';
import { useHubs, useRoute } from '../../backend/queries';
import LoadError from '../../components/ui/LoadError';
import { Icon, Skeleton } from '../../components/ui/ui';
import HubMap, { type HubMapItem } from '../map/HubMap';
import './guest.css';

// An opened route (RIA-116): its hubs in order, a schematic route map when hub coordinates are
// available, and how many bikes the guest can book at the first hub now (BR12).
export default function RoutePage() {
  const { t } = useTranslation('guest');
  const { routeId = '' } = useParams();
  const route = useRoute(routeId);
  const hubs = useHubs();

  const retry = () => void route.refetch();

  // Only a route never read can be missing: a refresh that fails keeps what is on screen
  // (RIA-1138).
  if (!route.data && route.isError) {
    return (
      <div className="route-detail-page">
        <Link to={PATHS.guestRoutes} viewTransition className="back-link">
          <Icon name="back" size={18} />
          {t('routes.back')}
        </Link>
        {isProblem(route.error, 404) ? (
          <p role="alert" className="form-error">
            {t('routes.notFound')}
          </p>
        ) : (
          <LoadError message={t('routes.loadError')} onRetry={retry} />
        )}
      </div>
    );
  }

  if (!route.data) {
    return (
      <div className="route-detail-page" aria-busy="true">
        <Skeleton width={200} height={24} />
      </div>
    );
  }

  const { name, stops, bookableBikesAtStart } = route.data;
  const start = stops[0];
  const hasBikes = bookableBikesAtStart > 0;
  const stopIds = stops.map((stop) => stop.hubId);
  const uniqueStopIds = [...new Set(stopIds)];
  const mapItems: HubMapItem[] = uniqueStopIds.flatMap((hubId) => {
    const hub = hubs.data?.find((h) => h.id === hubId);
    if (!hub) return [];
    const orderLabels = stops
      .map((s, i) => (s.hubId === hubId ? String(i + 1) : null))
      .filter((v): v is string => v !== null)
      .join(' · ');
    const isStart = hubId === start.hubId;
    return [
      {
        id: hub.id,
        latitude: hub.latitude,
        longitude: hub.longitude,
        to: PATHS.guestHub(hub.id),
        tone: hub.freeSlots === 0 ? 'full' : isStart && !hasBikes ? 'low' : 'ok',
        current: isStart,
        label: t('routes.mapStop', { name: hub.name, order: orderLabels }),
        content: (
          <>
            <span className="hubmap-text">{hub.name}</span>{' '}
            <span className="hubmap-meta">#{orderLabels}</span>
          </>
        ),
      },
    ];
  });

  return (
    <div className="route-detail-page">
      <header className="route-detail-head">
        <Link to={PATHS.guestRoutes} viewTransition className="back-link">
          <Icon name="back" size={18} />
          {t('routes.back')}
        </Link>
        {route.isError && <LoadError message={t('routes.loadError')} onRetry={retry} />}
        <h1 className="guest-title display">{name}</h1>
      </header>

      <div className="route-detail-grid">
        <div className="route-detail-main">
          <section className="route-start sq" aria-labelledby="route-start-title">
            <h2 id="route-start-title" className="section-title">
              {t('routes.start')}
            </h2>
            <p className="route-bikes">
              <span
                className={`route-bikes-dot ${hasBikes ? 'is-ok' : 'is-warn'}`}
                aria-hidden="true"
              />
              {hasBikes
                ? t('routes.bikes', { count: bookableBikesAtStart, hub: start.name })
                : t('routes.noBikes', { hub: start.name })}
            </p>
            <Link
              to={`${PATHS.guest}?hub=${encodeURIComponent(start.hubId)}`}
              className="btn btn-primary btn-md sq"
            >
              {t('routes.seeBikes', { hub: start.name })}
            </Link>
          </section>

          <div className="route-stops-card sq">
            <ol className="route-stops" aria-label={t('routes.stops')}>
              {stops.map((stop, index) => {
                const isEndpoint = index === 0 || index === stops.length - 1;
                return (
                  <li
                    key={`${stop.hubId}-${index}`}
                    className={`route-stop ${isEndpoint ? 'is-endpoint' : ''}`}
                  >
                    <span className="route-stop-number num" aria-hidden="true">
                      {index + 1}
                    </span>
                    <span className="route-stop-name">{stop.name}</span>
                  </li>
                );
              })}
            </ol>
          </div>
        </div>

        {mapItems.length >= 2 && (
          <div className="route-detail-map">
            <HubMap items={mapItems} label={name} routeStopIds={stopIds} />
            {mapItems.length < uniqueStopIds.length && (
              <p className="muted" role="status">
                {t('routes.mapIncomplete')}
              </p>
            )}
          </div>
        )}
        {mapItems.length < 2 && hubs.isError && (
          <div className="route-detail-map">
            <LoadError message={t('map.loadError')} onRetry={() => void hubs.refetch()} />
          </div>
        )}
      </div>
    </div>
  );
}
