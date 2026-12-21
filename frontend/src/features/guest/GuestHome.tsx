import { useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useNavigate, useSearchParams } from 'react-router';
import { useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { PATHS } from '../../app/paths';
import { isActiveTrip } from '../../backend/liveBackend';
import {
  useCurrentPass,
  useCurrentStay,
  useHubs,
  useMyTrips,
  usePassPrices,
  useBookBike,
  useCurrentReservation,
  useMyPasses,
  useStartTrip,
  keys,
} from '../../backend/queries';
import { VEHICLE_TYPES, type VehicleType } from '../../backend/types';
import LoadError from '../../components/ui/LoadError';
import { Icon } from '../../components/ui/ui';
import { errorMessageKey, useErrorText } from '../../lib/errors';
import { stayStartOptions } from '../../lib/stayStart';
import { formatMoney } from '../../lib/format';
import { useAuth } from '../auth/useAuth';
import BikeCodeSheet from './BikeCodeSheet';
import BuyPassSheet from './BuyPassSheet';
import HeldBike from './HeldBike';
import HubVehicles from './HubVehicles';
import NewStayCard from './NewStayCard';
import PassCard from './PassCard';
import { cheapestPrice } from './prices';
import './guest.css';

const EXPIRY_GRACE_MS = 250;

function focusedControl(): HTMLElement | null {
  return document.activeElement instanceof HTMLElement && document.activeElement !== document.body
    ? document.activeElement
    : null;
}

function greetingKey(hour: number): 'morning' | 'afternoon' | 'evening' {
  if (hour < 12) return 'morning';
  if (hour < 19) return 'afternoon';
  return 'evening';
}

// The guest's home: their pass, a running trip if there is one, and the bikes at the chosen hub.
// The chosen hub lives in the URL (?hub=), so it survives a reload and can be shared.
// The tab the arrow keys, Home and End move to (WAI-ARIA tabs), wrapping at the ends.
function hubTabTarget(key: string, index: number, count: number): number | null {
  switch (key) {
    case 'ArrowRight':
      return (index + 1) % count;
    case 'ArrowLeft':
      return (index - 1 + count) % count;
    case 'Home':
      return 0;
    case 'End':
      return count - 1;
    default:
      return null;
  }
}

export default function GuestHome() {
  const { t, i18n } = useTranslation('guest');
  const { state } = useAuth();
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const pass = useCurrentPass();
  const stay = useCurrentStay();
  const passes = useMyPasses();
  const prices = usePassPrices();
  const hubs = useHubs();
  const trips = useMyTrips();
  const start = useStartTrip();
  const book = useBookBike();
  const reservation = useCurrentReservation();
  const held = reservation.data ?? null;
  const errorText = useErrorText();
  const [buyOpen, setBuyOpen] = useState(false);
  const [codeOpen, setCodeOpen] = useState(false);
  const client = useQueryClient();
  // The control that had the focus when a request started: a button is disabled while its request
  // runs, which drops the focus to the page, so it gets the focus back after a refusal (WCAG 2.4.3).
  const refocus = useRef<HTMLElement | null>(null);
  const [focusHeld, setFocusHeld] = useState(false);
  const [bookingEnded, setBookingEnded] = useState(false);
  const previousHeld = useRef<typeof held>(null);
  // A button is disabled only once React has drawn the pending request, so a double tap can reach
  // the handler twice first. The second request would be refused (409) and its error shown over a
  // trip that did start, so a tap is ignored while a request of its kind is in flight.
  const startInFlight = useRef(false);
  const bookInFlight = useRef(false);

  const firstName = state.status === 'authenticated' ? (state.user.name ?? '').split(' ')[0] : '';
  const activeTrip = trips.data?.find(isActiveTrip);
  const hubId = params.get('hub') ?? hubs.data?.[0]?.id;
  const rawType = params.get('type');
  const typeFilter = VEHICLE_TYPES.includes(rawType as VehicleType)
    ? (rawType as VehicleType)
    : undefined;
  const selectType = (nextType: VehicleType | undefined) => {
    const next = new URLSearchParams(params);
    if (hubId) next.set('hub', hubId);
    if (nextType) next.set('type', nextType);
    else next.delete('type');
    setParams(next, { replace: true, preventScrollReset: true });
  };
  // With no hub to read from, the bikes section would claim there are no hubs (RIA-1138).
  const noHubToShow = hubs.isError && !hubId;
  // Without a pass an unlock can only fail, so buying one is the next step (BR1, BR4).
  const needsPass = pass.isSuccess && (!pass.data || pass.data.status === 'CLOSED');
  // A returning guest adds the stay of the new visit before anything else (BR1, RIA-1142). A pass
  // still open from the earlier stay, such as one with a bike not yet returned, stays in sight.
  const stayEnded = stay.data?.ended === true;
  const showPass = !stayEnded || !needsPass;
  const askForPass = () => {
    if (stayEnded) toast.error(t('start.errors.noStay'));
    else setBuyOpen(true);
  };
  // With no open pass, one that closed is shown as ended rather than as none yet (RIA-1140).
  const endedPass =
    pass.data === null ? passes.data?.find((p) => p.status === 'CLOSED') : undefined;
  const cheapest = cheapestPrice(prices.data ?? []);
  const fromPrice = cheapest
    ? formatMoney(cheapest.priceCents, cheapest.currency, i18n.language)
    : undefined;

  useEffect(() => {
    if (start.isPending || book.isPending || !refocus.current) return;
    refocus.current.focus();
    refocus.current = null;
  });

  // A booking ends at expiresAt (BR11): read it then, instead of up to a refresh later.
  // If the device clock is ahead of the server and the refetch still returns the booking, re-arm.
  const heldExpiresAt = held?.expiresAt;
  useEffect(() => {
    if (!heldExpiresAt) return;
    let cancelled = false;
    let timer = 0;
    const arm = (delay: number) => {
      timer = window.setTimeout(() => {
        void reservation.refetch().then((result) => {
          if (!cancelled && result.data) arm(EXPIRY_GRACE_MS);
        });
      }, delay);
    };
    arm(Math.max(0, Date.parse(heldExpiresAt) - Date.now()) + EXPIRY_GRACE_MS);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
    // the refetch function is stable
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [heldExpiresAt]);

  // A booking that vanishes without a trip starting is announced, and the bikes it held are read again.
  useEffect(() => {
    const before = previousHeld.current;
    previousHeld.current = held;
    if (before && !held && !activeTrip) {
      setBookingEnded(true);
      void client.invalidateQueries({ queryKey: keys.hubs });
    }
    if (held) setBookingEnded(false);
  }, [held, activeTrip, client]);

  useEffect(() => {
    if (focusHeld) setFocusHeld(false);
  }, [focusHeld]);

  const startTrip = (vehicleCode: string) => {
    if (needsPass) {
      setCodeOpen(false);
      askForPass();
      return;
    }
    if (startInFlight.current) return;
    startInFlight.current = true;
    refocus.current = focusedControl();
    start.mutate(vehicleCode, {
      onSettled: () => {
        startInFlight.current = false;
      },
      onSuccess: (trip) => {
        setCodeOpen(false);
        void navigate(PATHS.guestTrip(trip.id), { viewTransition: true });
      },
      onError: (error) => {
        const map = {
          '409:No valid pass': 'guest:start.errors.noPass',
          '403': 'guest:start.errors.noStay',
          '422:Stay not started': 'guest:start.errors.stayNotStarted',
          '404': 'guest:start.errors.notFound',
          '409:Trip already in progress': 'guest:start.errors.oneAtATime',
          '409:Reservation held for another bike': 'guest:start.errors.reservedElsewhere',
          '409:Vehicle type not allowed': 'guest:start.errors.vehicleTypeNotAllowed',
          '409:Battery too low': 'guest:start.errors.lowBattery',
          '409': 'guest:start.errors.unavailable',
        };
        const needsPass = errorMessageKey(error, map) === 'guest:start.errors.noPass';
        toast.error(
          errorText(error, map, stayStartOptions(error, i18n.language)),
          needsPass
            ? { action: { label: t('pass.buy'), onClick: () => setBuyOpen(true) } }
            : undefined,
        );
      },
    });
  };

  // RIA-1098: the bike is held for 15 minutes (BR11); without a pass, buying one comes first.
  const bookBike = (vehicleCode: string) => {
    if (needsPass) {
      askForPass();
      return;
    }
    if (bookInFlight.current) return;
    bookInFlight.current = true;
    refocus.current = focusedControl();
    book.mutate(vehicleCode, {
      onSettled: () => {
        bookInFlight.current = false;
      },
      onSuccess: (booking) => {
        // The bike is now held, and its Unlock button is the next stop (WCAG 2.4.3).
        refocus.current = null;
        setFocusHeld(true);
        toast.success(t('booking.booked', { code: booking.vehicleCode }));
      },
      onError: (error) =>
        toast.error(
          errorText(
            error,
            {
              '409:No valid pass': 'guest:start.errors.noPass',
              '403': 'guest:start.errors.noStay',
              '422:Stay not started': 'guest:start.errors.stayNotStarted',
              '404': 'guest:start.errors.notFound',
              '409:Booking already held': 'guest:booking.errors.alreadyHeld',
              '409:Vehicle type not allowed': 'guest:start.errors.vehicleTypeNotAllowed',
              '409:Battery too low': 'guest:start.errors.lowBattery',
              '409': 'guest:start.errors.unavailable',
            },
            stayStartOptions(error, i18n.language),
          ),
        ),
    });
  };
  const starting = start.isPending ? start.variables : undefined;

  return (
    <div className="guest-home">
      {/* On wide screens this column stays beside the bikes: who you are, your trip, your pass. */}
      <div className="guest-side">
        <section className="guest-hello">
          <h1 className="guest-title display">
            {firstName
              ? t('home.hello', { context: greetingKey(new Date().getHours()), name: firstName })
              : t('home.helloAnon')}
          </h1>
        </section>

        {trips.isError && (
          <LoadError message={t('trips.loadError')} onRetry={() => void trips.refetch()} />
        )}

        {activeTrip && (
          <Link to={PATHS.guestTrip(activeTrip.id)} viewTransition className="trip-banner sq">
            <span className="trip-banner-dot" aria-hidden="true" />
            <span className="trip-banner-text">
              {t('home.activeTrip')} <span className="num">{activeTrip.vehicleCode}</span>
            </span>
            <Icon name="chevron" size={18} />
          </Link>
        )}

        {stayEnded && <NewStayCard />}

        {pass.isError && (
          <LoadError message={t('pass.loadError')} onRetry={() => void pass.refetch()} />
        )}
        {/* Without an answer, "no pass yet" would offer a guest a second pass. */}
        {showPass && !(pass.isError && !pass.data) && (
          <PassCard
            pass={endedPass ?? pass.data}
            loading={pass.isPending || (pass.data === null && passes.isPending)}
            onBuy={() => setBuyOpen(true)}
            fromPrice={fromPrice}
          />
        )}
      </div>

      <section className="hub-section" aria-labelledby="hub-heading">
        <div className="hub-section-head">
          <h2 id="hub-heading" className="section-title">
            {t('home.bikes')}
          </h2>
          <button type="button" className="text-btn" onClick={() => setCodeOpen(true)}>
            {t('home.haveCode')}
          </button>
        </div>

        {(hubs.data?.length ?? 0) > 1 && (
          <div className="hub-chips" role="tablist" aria-label={t('home.hubs')}>
            {hubs.data?.map((h, index) => (
              <button
                key={h.id}
                type="button"
                role="tab"
                aria-selected={h.id === hubId}
                // One Tab stop for the list (the selected tab, or the first if ?hub= matches none).
                tabIndex={
                  h.id === hubId || (!hubs.data?.some((x) => x.id === hubId) && index === 0)
                    ? 0
                    : -1
                }
                className="hub-chip"
                onClick={() => {
                  const next = new URLSearchParams(params);
                  next.set('hub', h.id);
                  setParams(next, { replace: true, preventScrollReset: true });
                }}
                onKeyDown={(event) => {
                  const target = hubTabTarget(event.key, index, hubs.data?.length ?? 0);
                  const nextHub = target === null ? undefined : hubs.data?.[target];
                  if (!nextHub) return;
                  event.preventDefault();
                  const next = new URLSearchParams(params);
                  next.set('hub', nextHub.id);
                  setParams(next, { replace: true, preventScrollReset: true });
                  const tabs = event.currentTarget.parentElement?.querySelectorAll('[role="tab"]');
                  (tabs?.[target ?? 0] as HTMLElement | undefined)?.focus();
                }}
              >
                {h.name}
                <span
                  className="num hub-chip-count"
                  title={t('home.hubDocked', { count: h.dockedBikes })}
                  aria-label={t('home.hubDocked', { count: h.dockedBikes })}
                >
                  {h.dockedBikes}
                </span>
              </button>
            ))}
          </div>
        )}

        <div className="hub-chips" role="toolbar" aria-label={t('bikes.filter.label')}>
          <button
            type="button"
            className="hub-chip"
            aria-pressed={!typeFilter}
            onClick={() => selectType(undefined)}
          >
            {t('bikes.filter.ALL')}
          </button>
          {VEHICLE_TYPES.map((type) => (
            <button
              key={type}
              type="button"
              className="hub-chip"
              aria-pressed={typeFilter === type}
              onClick={() => selectType(type)}
            >
              {t(`bikes.type.${type}`)}
            </button>
          ))}
        </div>

        {hubs.isError && (
          <LoadError message={t('home.hubsError')} onRetry={() => void hubs.refetch()} />
        )}
        {reservation.isError && (
          <LoadError message={t('booking.loadError')} onRetry={() => void reservation.refetch()} />
        )}

        <p role="status" className="visually-hidden">
          {bookingEnded ? t('booking.ended') : ''}
        </p>
        {held && !activeTrip && (
          <HeldBike
            booking={held}
            starting={starting === held.vehicleCode}
            onStart={startTrip}
            focusOnMount={focusHeld}
          />
        )}

        {!noHubToShow && (
          <HubVehicles
            hubId={hubId}
            typeFilter={typeFilter}
            hubsLoading={hubs.isPending}
            startingCode={starting}
            onStart={startTrip}
            onBook={held || activeTrip ? undefined : bookBike}
            bookingCode={book.isPending ? book.variables : undefined}
            quiet={needsPass}
            onUseCode={() => setCodeOpen(true)}
          />
        )}
      </section>

      <BuyPassSheet open={buyOpen} onOpenChange={setBuyOpen} />
      <BikeCodeSheet
        open={codeOpen}
        onOpenChange={setCodeOpen}
        onStart={startTrip}
        starting={start.isPending}
      />
    </div>
  );
}
