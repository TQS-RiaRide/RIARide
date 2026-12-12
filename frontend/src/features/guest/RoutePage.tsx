import { useTranslation } from 'react-i18next';
import { Link, useParams } from 'react-router';
import { PATHS } from '../../app/paths';
import { isProblem } from '../../backend/problem';
import { useRoute } from '../../backend/queries';
import LoadError from '../../components/ui/LoadError';
import { Icon, Skeleton } from '../../components/ui/ui';
import './guest.css';

// An opened route (RIA-116): its hubs in order and how many bikes the guest can book at the first
// one now (BR12), with a way to see them.
export default function RoutePage() {
  const { t } = useTranslation('guest');
  const { routeId = '' } = useParams();
  const route = useRoute(routeId);

  const retry = () => void route.refetch();

  // Only a route never read can be missing: a refresh that fails keeps what is on screen
  // (RIA-1138).
  if (!route.data && route.isError) {
    return (
      <div className="trips-page">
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
      <div className="trips-page" aria-busy="true">
        <Skeleton width={200} height={24} />
      </div>
    );
  }

  const { name, stops, bookableBikesAtStart } = route.data;
  const start = stops[0];

  return (
    <div className="trips-page">
      <Link to={PATHS.guestRoutes} viewTransition className="back-link">
        <Icon name="back" size={18} />
        {t('routes.back')}
      </Link>
      {route.isError && <LoadError message={t('routes.loadError')} onRetry={retry} />}
      <h1 className="guest-title display">{name}</h1>
      <section className="route-start sq" aria-labelledby="route-start-title">
        <h2 id="route-start-title" className="section-title">
          {t('routes.start')}
        </h2>
        <p className="route-bikes">
          {bookableBikesAtStart > 0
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
      <ol className="route-stops" aria-label={t('routes.stops')}>
        {stops.map((stop, index) => (
          <li key={`${stop.hubId}-${index}`} className="route-stop">
            <span className="route-stop-number num" aria-hidden="true">
              {index + 1}
            </span>
            <span>{stop.name}</span>
          </li>
        ))}
      </ol>
    </div>
  );
}
