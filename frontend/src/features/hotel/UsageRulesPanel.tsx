import { useId, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import {
  useChangeHotelVehicleTypeRule,
  useChangeUsageRule,
  useHotelVehicleTypeRules,
  useUsageRule,
} from '../../backend/queries';
import { VEHICLE_TYPES, type HotelVehicleTypeRule, type VehicleType } from '../../backend/types';
import LoadError from '../../components/ui/LoadError';
import { Button, Panel, Skeleton } from '../../components/ui/ui';
import { useErrorText } from '../../lib/errors';
import { minutesAsHours, parseHoursToMinutes } from './hours';

// The rules of use of the hotel group (RIA-96, RIA-3823): one maximum trip duration for the three
// hotels (BR7), and per-hotel allowed vehicle types (BR14). A change applies to trips that start
// from now on.
export default function UsageRulesPanel() {
  const { t } = useTranslation('hotel');
  const rule = useUsageRule();
  const vehicleRules = useHotelVehicleTypeRules();

  return (
    <Panel title={t('rules.title')} titleId="rules-title">
      <p className="prices-intro">{t('rules.intro')}</p>
      {rule.isPending && <Skeleton width={180} height={14} />}
      {rule.isError && (
        <LoadError message={t('rules.errors.load')} onRetry={() => void rule.refetch()} />
      )}
      {rule.data && <DurationForm minutes={rule.data.maxTripDurationMinutes} />}
      <div className="hotel-vehicle-rules">
        <h3 className="field-label">{t('rules.vehicleTypes.title')}</h3>
        <p className="prices-intro">{t('rules.vehicleTypes.intro')}</p>
        {vehicleRules.isPending && <Skeleton width={220} height={14} />}
        {vehicleRules.isError && (
          <LoadError
            message={t('rules.vehicleTypes.errors.load')}
            onRetry={() => void vehicleRules.refetch()}
          />
        )}
        {vehicleRules.data?.map((hotelRule) => (
          <HotelAllowedTypesForm key={hotelRule.hotelId} rule={hotelRule} />
        ))}
      </div>
    </Panel>
  );
}

function HotelAllowedTypesForm({ rule }: { rule: HotelVehicleTypeRule }) {
  const { t } = useTranslation('hotel');
  const change = useChangeHotelVehicleTypeRule();
  const errorText = useErrorText();
  const errorId = useId();
  const [selected, setSelected] = useState<VehicleType[]>(() => rule.allowedTypes);
  const [emptyError, setEmptyError] = useState(false);
  const [saved, setSaved] = useState(false);

  const toggle = (type: VehicleType) => {
    setSaved(false);
    setEmptyError(false);
    setSelected((prev) =>
      prev.includes(type) ? prev.filter((item) => item !== type) : [...prev, type],
    );
  };

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setSaved(false);
    if (selected.length === 0) {
      setEmptyError(true);
      return;
    }
    setEmptyError(false);
    change.mutate(
      { hotelId: rule.hotelId, allowedTypes: selected },
      { onSuccess: () => setSaved(true) },
    );
  };

  const failed = emptyError || change.isError;

  return (
    <form className="rules-form" onSubmit={submit} noValidate aria-label={rule.hotelName}>
      <p className="field-label">{rule.hotelName}</p>
      {saved && (
        <p role="status" className="prices-changed">
          {t('rules.vehicleTypes.changed', { hotel: rule.hotelName })}
        </p>
      )}
      <div className="price-form">
        {VEHICLE_TYPES.map((type) => (
          <label key={type} className="check">
            <input
              type="checkbox"
              checked={selected.includes(type)}
              onChange={() => toggle(type)}
              aria-describedby={failed ? errorId : undefined}
            />
            {t(`rules.vehicleTypes.types.${type}`)}
          </label>
        ))}
        <Button
          type="submit"
          busy={change.isPending}
          disabled={change.isPending}
          aria-label={t('rules.vehicleTypes.saveFor', { hotel: rule.hotelName })}
        >
          {t('rules.save')}
        </Button>
      </div>
      {failed && (
        <p id={errorId} role="alert" className="form-error">
          {emptyError
            ? t('rules.vehicleTypes.errors.empty')
            : errorText(change.error, {
                '400': 'hotel:rules.vehicleTypes.errors.empty',
                '403': 'hotel:rules.vehicleTypes.errors.forbidden',
              })}
        </p>
      )}
    </form>
  );
}

function DurationForm({ minutes }: { minutes: number }) {
  const { t, i18n } = useTranslation('hotel');
  const change = useChangeUsageRule();
  const errorText = useErrorText();
  const ids = { input: useId(), error: useId() };
  const [value, setValue] = useState(() => minutesAsHours(minutes, i18n.language));
  const [invalid, setInvalid] = useState(false);
  const [saved, setSaved] = useState<number | null>(null);

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setSaved(null);
    const next = parseHoursToMinutes(value);
    setInvalid(next === null);
    if (next === null) return;
    change.mutate(next, { onSuccess: (rule) => setSaved(rule.maxTripDurationMinutes) });
  };

  const failed = invalid || change.isError;

  return (
    <form className="rules-form" onSubmit={submit} noValidate>
      {saved !== null && (
        <p role="status" className="prices-changed">
          {t('rules.changed', { hours: minutesAsHours(saved, i18n.language) })}
        </p>
      )}
      <label className="field-label" htmlFor={ids.input}>
        {t('rules.maxDuration')}
      </label>
      <div className="price-form">
        <input
          id={ids.input}
          className="input num sq price-input"
          inputMode="decimal"
          autoComplete="off"
          value={value}
          onChange={(event) => setValue(event.target.value)}
          aria-invalid={failed || undefined}
          aria-describedby={failed ? ids.error : undefined}
        />
        <Button type="submit" busy={change.isPending} disabled={change.isPending}>
          {t('rules.save')}
        </Button>
      </div>
      {failed && (
        <p id={ids.error} role="alert" className="form-error">
          {invalid
            ? t('rules.errors.invalid')
            : errorText(change.error, {
                '400': 'hotel:rules.errors.invalid',
                '403': 'hotel:rules.errors.forbidden',
                '409': 'hotel:rules.errors.concurrent',
              })}
        </p>
      )}
    </form>
  );
}
