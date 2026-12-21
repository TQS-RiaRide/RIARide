import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { PATHS } from '../../app/paths';
import { useHubs, useMyPasses, useMyTrips } from '../../backend/queries';
import type { OvertimeStatus, PassRecord, Trip, TripOvertime } from '../../backend/types';
import LoadError from '../../components/ui/LoadError';
import { EmptyState, Icon, Skeleton } from '../../components/ui/ui';
import { formatDateTime, formatDuration, formatMoney } from '../../lib/format';
import './guest.css';
import Pagination from '../../components/ui/Pagination';
import PassCharges from './PassCharges';
import { usePagination } from '../../lib/pagination';

function durationSeconds(trip: Trip): number | null {
  if (!trip.startedAt || !trip.endedAt) return null;
  return (Date.parse(trip.endedAt) - Date.parse(trip.startedAt)) / 1000;
}

// The overtime of an ended trip that went over (RIA-88): charged, being charged or unpaid.
type OwedOvertime = TripOvertime & { status: Exclude<OvertimeStatus, 'NONE'> };

function overtimeOf(trip: Trip): OwedOvertime | null {
  const overtime = trip.overtime;
  if (trip.status !== 'ENDED' || !overtime || overtime.status === 'NONE') return null;
  return { ...overtime, status: overtime.status };
}

// The backend charges in euros; the guest's passes name the currency when there is one.
const DEFAULT_CURRENCY = 'EUR';

// The guest's trips and what they paid, newest first (RIA-118). Charges are the overtime of each
// trip that went over (RIA-88), and each pass bought with its deposit, closed passes included
// (RIA-1140).
export const TRIPS_PAGE_SIZE = 8;
export const CHARGES_PAGE_SIZE = 6;

type ChargeEntry =
  | { kind: 'overtime'; key: string; trip: Trip; overtime: OwedOvertime }
  | { kind: 'pass'; key: string; pass: PassRecord };

export default function TripsPage() {
  const { t, i18n } = useTranslation('guest');
  const trips = useMyTrips();
  const passes = useMyPasses();
  const hubs = useHubs();
  const hubName = (id: string | null) => hubs.data?.find((h) => h.id === id)?.name;
  const sorted = [...(trips.data ?? [])].sort((a, b) => b.requestedAt.localeCompare(a.requestedAt));
  const page = usePagination(sorted, TRIPS_PAGE_SIZE);
  const currency = passes.data?.[0]?.currency ?? DEFAULT_CURRENCY;
  const overtimeCharges = sorted.flatMap((trip) => {
    const overtime = overtimeOf(trip);
    return overtime ? [{ trip, overtime }] : [];
  });
  const chargeEntries: ChargeEntry[] = [
    ...overtimeCharges.map(({ trip, overtime }) => ({
      kind: 'overtime' as const,
      key: `overtime-${trip.id}`,
      trip,
      overtime,
    })),
    ...(passes.data ?? []).map((pass) => ({
      kind: 'pass' as const,
      key: `pass-${pass.id}`,
      pass,
    })),
  ];
  const chargesPage = usePagination(chargeEntries, CHARGES_PAGE_SIZE);
  const money = (cents: number) => formatMoney(cents, currency, i18n.language);

  return (
    <div className="trips-page">
      <h1 className="guest-title display">{t('trips.title')}</h1>

      <section aria-labelledby="trips-list" className="history-block">
        <h2 id="trips-list" className="section-title">
          {t('trips.trips')}
        </h2>
        {trips.isError && (
          <LoadError message={t('trips.loadError')} onRetry={() => void trips.refetch()} />
        )}
        <ul className="history sq" aria-busy={trips.isPending}>
          {trips.isPending &&
            [0, 1].map((i) => (
              <li key={i} className="history-row" aria-hidden="true">
                <Skeleton width={120} height={14} />
                <Skeleton width={60} height={14} />
              </li>
            ))}
          {trips.isSuccess && sorted.length === 0 && (
            <li>
              <EmptyState title={t('trips.emptyTitle')}>{t('trips.emptyBody')}</EmptyState>
            </li>
          )}
          {page.items.map((trip) => {
            const seconds = durationSeconds(trip);
            const overtime = overtimeOf(trip);
            return (
              <li key={trip.id}>
                <Link
                  to={PATHS.guestTrip(trip.id)}
                  viewTransition
                  className="history-row history-link"
                >
                  <span className="history-main">
                    <span className="history-title">
                      <span className="num">{trip.vehicleCode}</span>
                      {trip.endHubId && (
                        <span className="history-to">
                          {' '}
                          → {hubName(trip.endHubId) ?? t('trip.aHub')}
                        </span>
                      )}
                    </span>
                    <span className="history-sub">
                      {formatDateTime(trip.requestedAt, i18n.language)}
                      {trip.status !== 'ENDED' && ` · ${t(`trip.status.${trip.status}`)}`}
                      {overtime &&
                        ` · ${t('trips.overtime', { amount: money(overtime.amountCents) })}`}
                    </span>
                  </span>
                  <span className="num history-value">
                    {seconds === null ? '—' : formatDuration(seconds / 60, i18n.language)}
                  </span>
                  <Icon name="chevron" size={16} />
                </Link>
              </li>
            );
          })}
        </ul>
        <Pagination
          page={page.page}
          total={page.total}
          pageSize={TRIPS_PAGE_SIZE}
          onChange={page.setPage}
          label={t('trips.trips')}
        />
      </section>

      <section aria-labelledby="charges" className="history-block">
        <h2 id="charges" className="section-title">
          {t('trips.charges')}
        </h2>
        {/* The charges come from the passes and the trips; a failure of the trips is said above. */}
        {passes.isError && (
          <LoadError message={t('trips.chargesError')} onRetry={() => void passes.refetch()} />
        )}
        <ul className="history sq">
          {chargesPage.items.map((entry) =>
            entry.kind === 'overtime' ? (
              <li key={entry.key} className="history-row">
                <span className="history-main">
                  <span className="history-title">
                    {t('trips.overtimeCharge', { vehicle: entry.trip.vehicleCode })}
                  </span>
                  <span className="history-sub">
                    {formatDateTime(entry.trip.endedAt ?? entry.trip.requestedAt, i18n.language)} ·{' '}
                    {t(`trips.overtimeStatus.${entry.overtime.status}`)} ·{' '}
                    {t('trips.overtimeBlocks', { count: entry.overtime.blocks })}
                  </span>
                </span>
                <span className="num history-value">{money(entry.overtime.amountCents)}</span>
              </li>
            ) : (
              <PassCharges key={entry.key} pass={entry.pass} />
            ),
          )}
          {trips.isSuccess &&
            passes.isSuccess &&
            passes.data.length === 0 &&
            overtimeCharges.length === 0 && (
              <li>
                <EmptyState title={t('trips.noChargesTitle')} />
              </li>
            )}
        </ul>
        <Pagination
          page={chargesPage.page}
          total={chargesPage.total}
          pageSize={CHARGES_PAGE_SIZE}
          onChange={chargesPage.setPage}
          label={t('trips.charges')}
        />
      </section>
    </div>
  );
}
