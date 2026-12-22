import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useParams } from 'react-router';
import { toast } from 'sonner';
import { PATHS } from '../../app/paths';
import { isProblem } from '../../backend/problem';
import { useHubs, useMyPasses, useTrip } from '../../backend/queries';
import type { Trip } from '../../backend/types';
import LoadError from '../../components/ui/LoadError';
import { Button, EmptyState, Icon, Skeleton } from '../../components/ui/ui';
import { formatClock, formatDuration, formatMoney, formatTime } from '../../lib/format';
import { useNow } from '../../lib/hooks';
import EndTripSheet from './EndTripSheet';
import ProblemSheet from './ProblemSheet';
import './guest.css';

export const INCLUDED_SECONDS = 3 * 3600; // BR7

// The backend charges in euros; the guest's passes name the currency when there is one.
const DEFAULT_CURRENCY = 'EUR';

// Matches backend ReportProblemService.REPORT_WINDOW (Duration.ofMinutes(30)).
export const PROBLEM_REPORT_WINDOW_MS = 30 * 60 * 1000;

export function canReportProblem(trip: Trip, now: number): boolean {
  if (trip.status === 'IN_USE') return true;
  if (trip.status !== 'ENDED' || !trip.endedAt) return false;
  return now <= Date.parse(trip.endedAt) + PROBLEM_REPORT_WINDOW_MS;
}

// The time included before overtime: up to when the backend says overtime starts (RIA-88), the
// earliest of the rule of use, the pass expiry and the end of the stay; 3 h when it does not say.
function includedSeconds(trip: Trip): number {
  if (!trip.overtimeStartsAt || !trip.startedAt) return INCLUDED_SECONDS;
  return Math.max(0, (Date.parse(trip.overtimeStartsAt) - Date.parse(trip.startedAt)) / 1000);
}

function elapsedSeconds(trip: Trip, now: number): number {
  const from = Date.parse(trip.startedAt ?? trip.requestedAt);
  const to = trip.endedAt ? Date.parse(trip.endedAt) : now;
  return Math.max(0, (to - from) / 1000);
}

// One trip, from the unlock to the return. While telemetry has not confirmed the unlock the page
// polls every second (BR13); then it shows a running clock against the 3 h included (BR7).
export default function TripPage() {
  const { tripId } = useParams();
  const { t, i18n } = useTranslation('guest');
  const trip = useTrip(tripId);
  const hubs = useHubs();
  const currency = useMyPasses().data?.[0]?.currency ?? DEFAULT_CURRENCY;
  const now = useNow(1000);
  const [endOpen, setEndOpen] = useState(false);
  const [problemOpen, setProblemOpen] = useState(false);

  if (trip.isPending) {
    return (
      <div className="trip-page" aria-busy="true">
        <Skeleton width={160} height={14} />
        <Skeleton width="100%" height={180} radius={22} />
      </div>
    );
  }

  const retry = () => void trip.refetch();

  // Only a trip never read can be missing: a refresh that fails keeps what is on screen (RIA-1138).
  if (!trip.data) {
    if (!isProblem(trip.error, 404)) {
      return (
        <div className="trip-page">
          <Link to={PATHS.guest} viewTransition className="back-link">
            <Icon name="back" size={18} />
            {t('trip.backToBikes')}
          </Link>
          <LoadError message={t('trip.loadError')} onRetry={retry} />
        </div>
      );
    }
    return (
      <EmptyState
        title={t('trip.notFound')}
        action={<Link to={PATHS.guest}>{t('trip.backToBikes')}</Link>}
      >
        {t('trip.notFoundBody')}
      </EmptyState>
    );
  }

  const current = trip.data;
  const seconds = elapsedSeconds(current, now);
  const included = includedSeconds(current);
  const overtime = Math.max(0, seconds - included);
  const endHub = hubs.data?.find((h) => h.id === current.endHubId);

  return (
    <div className="trip-page">
      <Link to={PATHS.guest} viewTransition className="back-link">
        <Icon name="back" size={18} />
        {t('trip.backToBikes')}
      </Link>

      {trip.isError && <LoadError message={t('trip.loadError')} onRetry={retry} />}

      <section
        className={`trip-card trip-${current.status.toLowerCase()} sq`}
        aria-labelledby="trip-title"
      >
        <div className="trip-card-head">
          <h1 id="trip-title" className="trip-title">
            <span className="trip-status-chip">
              <span className="trip-status-dot" aria-hidden="true" />
              {t(`trip.status.${current.status}`)}
            </span>
            <span className="num trip-bike" style={{ viewTransitionName: 'trip-bike' }}>
              {current.vehicleCode}
            </span>
          </h1>
        </div>

        {current.status === 'STARTING' && (
          <div className="trip-unlocking" role="status">
            <span className="unlock-ring" aria-hidden="true" />
            <p>{t('trip.unlocking')}</p>
          </div>
        )}

        {current.status === 'FAILED' && (
          <p role="alert" className="trip-failed">
            {t('trip.failed', { code: current.vehicleCode })}
          </p>
        )}

        {(current.status === 'IN_USE' || current.status === 'ENDED') && (
          <>
            <p
              className="trip-clock num"
              aria-label={t('trip.elapsedLabel', {
                time: formatDuration(seconds / 60, i18n.language),
              })}
            >
              {formatClock(seconds)}
            </p>
            <div className="trip-track" aria-hidden="true">
              <span
                className="trip-track-fill"
                style={{
                  transform: `scaleX(${included > 0 ? Math.min(seconds / included, 1) : 1})`,
                }}
              />
            </div>
            {overtime > 0 && (
              <p className="trip-note">
                {t('trip.overtime', { time: formatDuration(overtime / 60, i18n.language) })}
              </p>
            )}
            {current.status === 'IN_USE' && overtime === 0 && (
              <p className="trip-note">
                {t('trip.included', {
                  time: formatDuration((included - seconds) / 60, i18n.language),
                  total: formatDuration(included / 60, i18n.language),
                })}
              </p>
            )}
          </>
        )}

        {current.status === 'ENDED' && current.overtime && current.overtime.status !== 'NONE' && (
          <p className="trip-overtime-charge">
            {t(`trip.overtimeCharge.${current.overtime.status}`, {
              amount: formatMoney(current.overtime.amountCents, currency, i18n.language),
              count: current.overtime.blocks,
            })}
          </p>
        )}

        {current.status === 'ENDED' && current.endedAt && (
          <p className="trip-ended" role="status">
            {t('trip.endedAt', {
              hub: endHub?.name ?? t('trip.aHub'),
              time: formatTime(current.endedAt, i18n.language),
            })}
          </p>
        )}
      </section>

      {current.status === 'IN_USE' && (
        <Button
          variant="primary"
          size="lg"
          className="trip-end-btn"
          onClick={() => setEndOpen(true)}
        >
          {t('trip.end')}
        </Button>
      )}

      {canReportProblem(current, now) && (
        <Button variant="ghost" className="trip-problem-btn" onClick={() => setProblemOpen(true)}>
          {t('trip.reportProblem')}
        </Button>
      )}

      <ProblemSheet
        open={problemOpen}
        onOpenChange={setProblemOpen}
        tripId={current.id}
        onReported={() => toast.success(t('problem.done'))}
      />

      <EndTripSheet
        open={endOpen}
        onOpenChange={setEndOpen}
        tripId={current.id}
        onEnded={(hubName) => toast.success(t('trip.endedToast', { hub: hubName }))}
      />
    </div>
  );
}
