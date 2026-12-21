import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { PATHS } from '../../app/paths';
import { useRoutes } from '../../backend/queries';
import LoadError from '../../components/ui/LoadError';
import { EmptyState, Icon, Skeleton } from '../../components/ui/ui';
import { useErrorText } from '../../lib/errors';
import './guest.css';

// The routes the hotel group suggests (RIA-116), in the order the platform gives: those from the
// guest's hotel first. Each opens on its hubs and the bikes to book at the start.
export default function RoutesPage() {
  const { t } = useTranslation('guest');
  const routes = useRoutes();
  const errorText = useErrorText();

  return (
    <div className="routes-page">
      <header className="routes-page-head">
        <h1 className="guest-title display">{t('routes.title')}</h1>
        <p className="route-intro">{t('routes.intro')}</p>
      </header>
      {routes.isError && (
        <LoadError message={errorText(routes.error)} onRetry={() => void routes.refetch()} />
      )}
      <ul className="route-cards" aria-busy={routes.isPending}>
        {routes.isPending &&
          [0, 1].map((i) => (
            <li key={i} className="route-card sq" aria-hidden="true">
              <Skeleton width={180} height={18} />
              <Skeleton width="75%" height={13} />
            </li>
          ))}
        {routes.isSuccess && routes.data.length === 0 && (
          <li>
            <EmptyState title={t('routes.emptyTitle')}>{t('routes.emptyBody')}</EmptyState>
          </li>
        )}
        {routes.data?.map((route) => (
          <li key={route.id}>
            <Link to={PATHS.guestRoute(route.id)} viewTransition className="route-card sq">
              <span className="route-card-main">
                <span className="route-card-title">{route.name}</span>
                <span className="route-card-stops">
                  {route.stops.map((s) => s.name).join(' → ')}
                </span>
              </span>
              <Icon name="chevron" size={18} />
            </Link>
          </li>
        ))}
      </ul>
    </div>
  );
}
