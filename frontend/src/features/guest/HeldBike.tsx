import { useEffect, useId, useRef } from 'react';
import { useTranslation } from 'react-i18next';
import type { Reservation } from '../../backend/types';
import { Button } from '../../components/ui/ui';
import { formatTime } from '../../lib/format';

interface HeldBikeProps {
  booking: Reservation;
  starting: boolean;
  onStart: (code: string) => void;
  /** Moves the focus to Unlock when the card appears, after the guest booked this bike. */
  focusOnMount?: boolean;
}

const MINUTE_MS = 60_000;

// The bike booked for the guest (RIA-1098), held until expiresAt (BR11). It is no longer in the
// hub's list of bookable bikes, so it is unlocked from here; the trip uses the booking.
export default function HeldBike({
  booking,
  starting,
  onStart,
  focusOnMount = false,
}: HeldBikeProps) {
  const { t, i18n } = useTranslation('guest');
  const titleId = useId();
  const unlock = useRef<HTMLButtonElement>(null);
  useEffect(() => {
    if (focusOnMount) unlock.current?.focus();
  }, [focusOnMount]);
  const minutes = Math.round(
    (Date.parse(booking.expiresAt) - Date.parse(booking.createdAt)) / MINUTE_MS,
  );

  return (
    <section className="held-bike sq" aria-labelledby={titleId}>
      <h3 id={titleId} className="held-bike-title">
        {t('booking.title')}
      </h3>
      <p className="held-bike-text">
        {t('booking.held', {
          code: booking.vehicleCode,
          minutes,
          time: formatTime(booking.expiresAt, i18n.language),
        })}
      </p>
      <Button
        ref={unlock}
        variant="primary"
        onClick={() => onStart(booking.vehicleCode)}
        busy={starting}
        disabled={starting}
        aria-label={t('bikes.unlockBike', { code: booking.vehicleCode })}
      >
        {t('bikes.unlock')}
      </Button>
    </section>
  );
}
