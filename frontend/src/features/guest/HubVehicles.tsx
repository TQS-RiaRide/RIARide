import { useTranslation } from 'react-i18next';
import { useHubVehicles } from '../../backend/queries';
import type { VehicleType } from '../../backend/types';
import LoadError from '../../components/ui/LoadError';
import { BatteryMeter, Button, EmptyState, Skeleton } from '../../components/ui/ui';
import { estimatedRangeKm } from '../../lib/format';
import Pagination from '../../components/ui/Pagination';
import { usePagination } from '../../lib/pagination';

interface HubVehiclesProps {
  hubId: string | undefined;
  typeFilter?: VehicleType;
  hubsLoading: boolean;
  startingCode: string | undefined;
  onStart: (code: string) => void;
  /** Books a bike in advance (RIA-1098); left out while the guest already holds one. */
  onBook?: (code: string) => void;
  bookingCode?: string;
  onUseCode: () => void;
  /** Without a usable pass, Unlock is not the main action, so it is not drawn as one. */
  quiet?: boolean;
}

function SkeletonRows() {
  return (
    <>
      {[0, 1, 2].map((i) => (
        <li key={i} className="bike-row" aria-hidden="true">
          <span className="bike-main">
            <Skeleton width={64} height={14} />
            <Skeleton width={120} height={10} />
          </span>
          <Skeleton width={116} height={44} radius={14} />
        </li>
      ))}
    </>
  );
}

// The bookable bikes at one hub, the fullest battery first (RIA-53). Bikes that cannot be
// unlocked (booked, under repair, or below 20 %, BR12) are only counted. Skeleton rows hold the
// layout while the list loads, and the cached list stays on screen while it refreshes.
export const BIKES_PAGE_SIZE = 8;

export default function HubVehicles({
  hubId,
  typeFilter,
  hubsLoading,
  startingCode,
  onStart,
  onBook,
  bookingCode,
  onUseCode,
  quiet = false,
}: HubVehiclesProps) {
  const busy = startingCode !== undefined || bookingCode !== undefined;
  const { t } = useTranslation('guest');
  const vehicles = useHubVehicles(hubId, typeFilter);
  const bookable = (vehicles.data ?? [])
    .filter((vehicle) => vehicle.bookable)
    .sort((a, b) => (b.batteryPct ?? 0) - (a.batteryPct ?? 0));
  const page = usePagination(bookable, BIKES_PAGE_SIZE, hubId ?? '');

  if (!hubId && !hubsLoading) {
    return (
      <EmptyState
        tone="note"
        title={t('bikes.noHubsTitle')}
        action={
          <Button variant="primary" onClick={onUseCode}>
            {t('home.haveCode')}
          </Button>
        }
      >
        {t('bikes.noHubsBody')}
      </EmptyState>
    );
  }

  const all = vehicles.data ?? [];
  const unavailable = all.length - bookable.length;

  return (
    <div className="bike-panel sq">
      {/* No network: the refresh waits instead of failing, so the list may be older than it looks. */}
      {vehicles.isSuccess && vehicles.fetchStatus === 'paused' && (
        <p role="status" className="form-error load-error">
          {t('bikes.offline')}
        </p>
      )}
      {vehicles.isError && (
        <LoadError
          message={t(vehicles.data ? 'bikes.loadError' : 'bikes.loadErrorEmpty')}
          onRetry={() => void vehicles.refetch()}
        />
      )}
      <ul className="bike-list" aria-busy={vehicles.isPending || hubsLoading}>
        {(vehicles.isPending || hubsLoading) && <SkeletonRows />}
        {vehicles.isSuccess && all.length === 0 && (
          <li>
            <EmptyState title={t('bikes.emptyTitle')}>{t('bikes.emptyBody')}</EmptyState>
          </li>
        )}
        {page.items.map((vehicle) => (
          <li key={vehicle.code} className="bike-row">
            <span className="bike-main">
              <span className="bike-code num">{vehicle.code}</span>
              <span className="bike-meta">
                <span>{t(`bikes.type.${vehicle.type}`)}</span>
                <BatteryMeter pct={vehicle.batteryPct} />
                {vehicle.batteryPct !== null && (
                  <span className="num">
                    {t('bikes.range', { km: estimatedRangeKm(vehicle.batteryPct) })}
                  </span>
                )}
              </span>
            </span>
            <span className="bike-actions">
              {onBook && (
                <Button
                  variant="secondary"
                  onClick={() => onBook(vehicle.code)}
                  busy={bookingCode === vehicle.code}
                  disabled={busy}
                  aria-label={t('bikes.bookBike', { code: vehicle.code })}
                >
                  {t('bikes.book')}
                </Button>
              )}
              <Button
                variant={quiet ? 'secondary' : 'primary'}
                onClick={() => onStart(vehicle.code)}
                busy={startingCode === vehicle.code}
                disabled={busy}
                aria-label={t('bikes.unlockBike', { code: vehicle.code })}
              >
                {t('bikes.unlock')}
              </Button>
            </span>
          </li>
        ))}
        {vehicles.isSuccess && all.length > 0 && bookable.length === 0 && (
          <li>
            <EmptyState title={t('bikes.noneBookableTitle')}>
              {t('bikes.noneBookableBody')}
            </EmptyState>
          </li>
        )}
        {unavailable > 0 && (
          <li className="bike-row bike-row-off bike-unavailable">
            {t('bikes.unavailable', { count: unavailable })}
          </li>
        )}
      </ul>
      <Pagination
        page={page.page}
        total={page.total}
        pageSize={BIKES_PAGE_SIZE}
        onChange={page.setPage}
        label={t('home.bikes')}
      />
    </div>
  );
}
