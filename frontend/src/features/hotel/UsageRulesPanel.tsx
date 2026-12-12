import { useId, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { useChangeUsageRule, useUsageRule } from '../../backend/queries';
import LoadError from '../../components/ui/LoadError';
import { Button, Panel, Skeleton } from '../../components/ui/ui';
import { useErrorText } from '../../lib/errors';
import { minutesAsHours, parseHoursToMinutes } from './hours';

// The rules of use of the hotel group (RIA-96): one maximum trip duration for the three hotels
// (BR7). A change applies to trips that start from now on.
export default function UsageRulesPanel() {
  const { t } = useTranslation('hotel');
  const rule = useUsageRule();

  return (
    <Panel title={t('rules.title')} titleId="rules-title">
      <p className="prices-intro">{t('rules.intro')}</p>
      {rule.isPending && <Skeleton width={180} height={14} />}
      {rule.isError && (
        <LoadError message={t('rules.errors.load')} onRetry={() => void rule.refetch()} />
      )}
      {rule.data && <DurationForm minutes={rule.data.maxTripDurationMinutes} />}
    </Panel>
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
