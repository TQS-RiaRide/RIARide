import { useId, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { useHubs, usePublishRoute, useRoutes } from '../../backend/queries';
import type { Hub, SuggestedRoute } from '../../backend/types';
import LoadError from '../../components/ui/LoadError';
import { Button, EmptyState, Icon, Panel } from '../../components/ui/ui';
import { useErrorText } from '../../lib/errors';
import { useManagedHotels } from './managedHotels';

// The platform's limits (RIA-115): 3 to 12 stops, so up to 10 between the start and the return.
const MAX_MIDDLE_STOPS = 10;
const MAX_NAME_LENGTH = 80;

type LocalError = 'name' | 'start' | 'stops' | 'repeated';

// The checks the platform makes, so a manager is told before the route is sent.
function localError(name: string, start: string, middle: string[]): LocalError | null {
  const trimmed = name.trim();
  if (!trimmed || trimmed.length > MAX_NAME_LENGTH) return 'name';
  if (!start) return 'start';
  if (middle.length === 0) return 'stops';
  const all = [start, ...middle, start];
  return all.some((id, i) => i > 0 && all[i - 1] === id) ? 'repeated' : null;
}

// Suggested routes (RIA-115): a hotel manager publishes one from their hotel's hub back to the same
// hub, with the stops in between in order; the platform refuses another hotel (Product Owner,
// 2 December). The routes already published are listed below.
export default function RoutesPanel() {
  const { t } = useTranslation('hotel');
  const hubs = useHubs();
  const routes = useRoutes();
  const publish = usePublishRoute();
  const hotelNames: readonly string[] = useManagedHotels().map((hotel) => hotel.name);
  const errorText = useErrorText();
  const ids = { name: useId(), start: useId(), stop: useId(), error: useId() };
  const [name, setName] = useState('');
  const [start, setStart] = useState('');
  const [stops, setStops] = useState<string[]>(['']);
  const [invalid, setInvalid] = useState<LocalError | null>(null);
  const [published, setPublished] = useState<SuggestedRoute | null>(null);

  const allHubs = hubs.data ?? [];
  // The platform refuses a route from another hotel, so only the user's hotels are offered
  // (RIA-1132).
  const hotelHubs = allHubs.filter(
    (hub) => hub.kind === 'HOTEL' && hub.hotel != null && hotelNames.includes(hub.hotel),
  );
  const nameOf = (id: string) => allHubs.find((hub) => hub.id === id)?.name ?? '';
  const middle = stops.filter(Boolean);
  const preview = start ? [start, ...middle, start].map(nameOf).join(' → ') : null;

  // A fixed field clears the error found before sending; the platform's answer stays until the
  // next try.
  const change =
    <T,>(set: (value: T) => void) =>
    (value: T) => {
      setInvalid(null);
      set(value);
    };

  const setStop = change((args: { index: number; value: string }) =>
    setStops((current) => current.map((stop, i) => (i === args.index ? args.value : stop))),
  );

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setPublished(null);
    const local = localError(name, start, middle);
    setInvalid(local);
    if (local) return;
    publish.mutate(
      { name: name.trim(), hubIds: [start, ...middle, start] },
      {
        onSuccess: (route) => {
          setPublished(route);
          setName('');
          setStart('');
          setStops(['']);
        },
      },
    );
  };

  const failed = invalid !== null || publish.isError;

  return (
    <Panel title={t('routes.title')} titleId="routes-title">
      {hubs.isError && (
        <LoadError message={t('capacity.errors.load')} onRetry={() => void hubs.refetch()} />
      )}
      <form className="stay-form route-form" onSubmit={submit} noValidate>
        {published && (
          <p role="status" className="route-published">
            {t('routes.published', { name: published.name })}
          </p>
        )}
        <div className="field">
          <label className="field-label" htmlFor={ids.name}>
            {t('routes.name')}
          </label>
          <input
            id={ids.name}
            className="input sq"
            value={name}
            onChange={(event) => change(setName)(event.target.value)}
            maxLength={MAX_NAME_LENGTH}
            autoComplete="off"
            aria-invalid={invalid === 'name' || undefined}
            aria-describedby={invalid === 'name' ? ids.error : undefined}
          />
        </div>
        <div className="field">
          <label className="field-label" htmlFor={ids.start}>
            {t('routes.start')}
          </label>
          <select
            id={ids.start}
            className="input sq"
            value={start}
            onChange={(event) => change(setStart)(event.target.value)}
            aria-invalid={invalid === 'start' || undefined}
            aria-describedby={invalid === 'start' ? ids.error : undefined}
          >
            <option value="">{t('routes.chooseHotel')}</option>
            {hotelHubs.map((hub) => (
              <option key={hub.id} value={hub.id}>
                {hub.name}
              </option>
            ))}
          </select>
        </div>
        {stops.map((stop, index) => (
          <StopField
            key={index}
            id={`${ids.stop}-${index}`}
            index={index}
            value={stop}
            hubs={allHubs}
            invalid={invalid === 'stops' || invalid === 'repeated'}
            errorId={ids.error}
            onChange={(value) => setStop({ index, value })}
            onRemove={
              stops.length > 1
                ? () => setStops((current) => current.filter((_, i) => i !== index))
                : undefined
            }
          />
        ))}
        <Button
          onClick={() => setStops((current) => [...current, ''])}
          disabled={stops.length >= MAX_MIDDLE_STOPS}
        >
          <Icon name="plus" size={16} />
          {t('routes.addStop')}
        </Button>
        {preview && <p className="route-preview">{preview}</p>}
        {failed && (
          <p id={ids.error} role="alert" className="form-error">
            {invalid
              ? t(`routes.errors.${invalid}`)
              : errorText(publish.error, {
                  '400': 'hotel:routes.errors.refused',
                  '403': 'hotel:routes.errors.otherHotel',
                })}
          </p>
        )}
        <Button
          type="submit"
          variant="primary"
          size="lg"
          busy={publish.isPending}
          disabled={publish.isPending}
        >
          {t('routes.publish')}
        </Button>
      </form>
      {routes.isError && (
        <LoadError message={t('routes.loadError')} onRetry={() => void routes.refetch()} />
      )}
      <ul className="stays" aria-label={t('routes.list')} aria-busy={routes.isPending}>
        {routes.isSuccess && routes.data.length === 0 && (
          <li>
            <EmptyState title={t('routes.emptyTitle')} />
          </li>
        )}
        {routes.data?.map((route) => (
          <li key={route.id} className="stay-row">
            <span className="stay-main">
              <span className="stay-name">{route.name}</span>
              <span className="stay-sub">{route.stops.map((s) => s.name).join(' → ')}</span>
            </span>
          </li>
        ))}
      </ul>
    </Panel>
  );
}

function StopField({
  id,
  index,
  value,
  hubs,
  invalid,
  errorId,
  onChange,
  onRemove,
}: {
  id: string;
  index: number;
  value: string;
  hubs: Hub[];
  invalid: boolean;
  errorId: string;
  onChange: (value: string) => void;
  onRemove?: () => void;
}) {
  const { t } = useTranslation('hotel');
  const number = index + 1;
  return (
    <div className="field route-stop-field">
      <label className="field-label" htmlFor={id}>
        {t('routes.stop', { number })}
      </label>
      <div className="route-stop-row">
        <select
          id={id}
          className="input sq"
          value={value}
          onChange={(event) => onChange(event.target.value)}
          aria-invalid={invalid || undefined}
          aria-describedby={invalid ? errorId : undefined}
        >
          <option value="">{t('routes.chooseHub')}</option>
          {hubs.map((hub) => (
            <option key={hub.id} value={hub.id}>
              {hub.name}
            </option>
          ))}
        </select>
        {onRemove && (
          <Button onClick={onRemove} aria-label={t('routes.removeStop', { number })}>
            <Icon name="close" size={16} />
          </Button>
        )}
      </div>
    </div>
  );
}
