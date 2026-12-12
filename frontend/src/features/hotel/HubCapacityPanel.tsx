import { useId, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { HOTELS } from '../../backend/hotels';
import { MAX_CAPACITY, MIN_CAPACITY } from '../../backend/hubCapacity';
import { useChangeHubCapacity, useHubs } from '../../backend/queries';
import type { Hub } from '../../backend/types';
import LoadError from '../../components/ui/LoadError';
import { Button, Panel, Skeleton } from '../../components/ui/ui';
import { useErrorText } from '../../lib/errors';
import { useAuth } from '../auth/useAuth';

const WHOLE_NUMBER = /^\d{1,4}$/;

/** A capacity as typed, or null when it is not a whole number from 1 to 50. */
function parseCapacity(text: string): number | null {
  const trimmed = text.trim();
  if (!WHOLE_NUMBER.test(trimmed)) return null;
  const capacity = Number(trimmed);
  return capacity >= MIN_CAPACITY && capacity <= MAX_CAPACITY ? capacity : null;
}

// How many bikes each hub takes (RIA-96, BR10). A hotel manager changes the hubs of their own hotel
// and the tourist spots, which belong to no hotel of the group (the backend refuses another
// hotel's hubs); an admin, every hub.
export default function HubCapacityPanel() {
  const { t } = useTranslation('hotel');
  const { state } = useAuth();
  const hubs = useHubs();
  const [saved, setSaved] = useState<{ name: string; capacity: number } | null>(null);
  const user = state.status === 'authenticated' ? state.user : null;
  const isAdmin = user?.roles.includes('ADMIN') ?? false;
  const hotelName = HOTELS.find((hotel) => hotel.id === user?.hotelId)?.name;
  const editable = (hubs.data ?? []).filter(
    (hub: Hub) =>
      isAdmin ||
      hub.kind === 'TOURIST_SPOT' ||
      (hotelName !== undefined && hub.hotel === hotelName),
  );

  return (
    <Panel title={t('capacity.title')} titleId="capacity-title">
      <p className="prices-intro">{t('capacity.intro')}</p>
      {saved && (
        <p role="status" className="prices-changed">
          {t('capacity.changed', { hub: saved.name, count: saved.capacity })}
        </p>
      )}
      {hubs.isPending && <Skeleton width={180} height={14} />}
      {hubs.isError && (
        <LoadError message={t('capacity.errors.load')} onRetry={() => void hubs.refetch()} />
      )}
      {hubs.isSuccess && editable.length === 0 && (
        <p className="prices-intro">{t('capacity.none')}</p>
      )}
      <dl className="prices">
        {editable.map((hub) => (
          // Keyed by the hub, so a save keeps the row and the keyboard focus on its field.
          <CapacityRow
            key={hub.id}
            hub={hub}
            onStart={() => setSaved(null)}
            onSaved={(capacity) => setSaved({ name: hub.name, capacity })}
          />
        ))}
      </dl>
    </Panel>
  );
}

function CapacityRow({
  hub,
  onStart,
  onSaved,
}: {
  hub: Hub;
  onStart: () => void;
  onSaved: (capacity: number) => void;
}) {
  const { t } = useTranslation('hotel');
  const change = useChangeHubCapacity();
  const errorText = useErrorText();
  const ids = { input: useId(), error: useId() };
  const [value, setValue] = useState(String(hub.capacity));
  // The field shows the platform's value again when it changes, after a save or a refetch.
  const [shown, setShown] = useState(hub.capacity);
  if (shown !== hub.capacity) {
    setShown(hub.capacity);
    setValue(String(hub.capacity));
  }
  const [invalid, setInvalid] = useState(false);

  // The button saves, and so does Enter. A phone's numeric keypad may have no Enter key.
  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    onStart();
    const capacity = parseCapacity(value);
    setInvalid(capacity === null);
    if (capacity === null) return;
    change.mutate(
      { hubId: hub.id, capacity },
      { onSuccess: (changed) => onSaved(changed.capacity) },
    );
  };

  const failed = invalid || change.isError;

  return (
    <div className="price-row">
      <dt>
        {hub.name}
        <span className="price-rule">{t('capacity.docked', { count: hub.dockedBikes })}</span>
      </dt>
      <dd>
        <form className="price-form" onSubmit={submit} noValidate>
          <label className="visually-hidden" htmlFor={ids.input}>
            {t('capacity.label', { hub: hub.name })}
          </label>
          <input
            id={ids.input}
            className="input num sq price-input"
            inputMode="numeric"
            autoComplete="off"
            value={value}
            onChange={(event) => setValue(event.target.value)}
            aria-invalid={failed || undefined}
            aria-describedby={failed ? ids.error : undefined}
          />
          <Button
            type="submit"
            busy={change.isPending}
            disabled={change.isPending}
            aria-label={t('capacity.saveLabel', { hub: hub.name })}
          >
            {t('capacity.save')}
          </Button>
        </form>
        {failed && (
          <p id={ids.error} role="alert" className="form-error">
            {invalid
              ? t('capacity.errors.invalid')
              : errorText(change.error, {
                  '400': 'hotel:capacity.errors.invalid',
                  '403': 'hotel:capacity.errors.forbidden',
                  '409': 'hotel:capacity.errors.belowDocked',
                })}
          </p>
        )}
      </dd>
    </div>
  );
}
