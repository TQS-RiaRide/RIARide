import { useId, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { useChangePassPrice, usePassPrices } from '../../backend/queries';
import type { PassPrice } from '../../backend/types';
import LoadError from '../../components/ui/LoadError';
import { Button, Panel, Skeleton } from '../../components/ui/ui';
import { useErrorText } from '../../lib/errors';
import { formatMoney } from '../../lib/format';

// The platform's limits (RIA-121): from 0.01 EUR to 500.00 EUR, in whole cents.
const MAX_PRICE_CENTS = 50_000;
const AMOUNT = /^(\d{1,3})(?:[.,](\d{1,2}))?$/;

/** Euros as a person types them ("12", "12.5", "12,50") in cents, or null outside the limits. */
function parsePriceCents(text: string): number | null {
  const match = AMOUNT.exec(text.trim());
  if (!match) return null;
  const cents = Number(match[1]) * 100 + Number((match[2] ?? '').padEnd(2, '0'));
  return cents >= 1 && cents <= MAX_PRICE_CENTS ? cents : null;
}

function editable(cents: number, language: string): string {
  const text = (cents / 100).toFixed(2);
  return language.startsWith('pt') ? text.replace('.', ',') : text;
}

// The base pass prices, one per pass type for the three hotels (BR3), which hotel managers and
// admins change here (RIA-121). The deposit (BR5) is shown, not changed.
export default function PassPricesPanel() {
  const { t, i18n } = useTranslation('hotel');
  const { t: tg } = useTranslation('guest');
  const prices = usePassPrices();
  const [changed, setChanged] = useState<PassPrice | null>(null);
  const deposit = prices.data?.[0];

  return (
    <Panel title={t('prices.title')} titleId="prices-title">
      <p className="prices-intro">{t('prices.intro')}</p>
      {changed && (
        <p role="status" className="prices-changed">
          {t('prices.changed', {
            pass: tg(`passTypes.${changed.passType}.name`),
            price: formatMoney(changed.priceCents, changed.currency, i18n.language),
          })}
        </p>
      )}
      {prices.isError && (
        <LoadError message={t('prices.errors.load')} onRetry={() => void prices.refetch()} />
      )}
      <dl className="prices" aria-busy={prices.isPending}>
        {prices.isPending && <Skeleton width={180} height={14} />}
        {prices.data?.map((price) => (
          // Keyed by the type, so a save keeps the row and the keyboard focus on its field.
          <PriceRow
            key={price.passType}
            price={price}
            onStart={() => setChanged(null)}
            onChanged={setChanged}
          />
        ))}
        {deposit && (
          <div className="price-row">
            <dt>{t('prices.deposit')}</dt>
            <dd className="num">
              {formatMoney(deposit.depositCents, deposit.currency, i18n.language)}
            </dd>
          </div>
        )}
      </dl>
    </Panel>
  );
}

function PriceRow({
  price,
  onStart,
  onChanged,
}: {
  price: PassPrice;
  onStart: () => void;
  onChanged: (price: PassPrice) => void;
}) {
  const { t, i18n } = useTranslation('hotel');
  const { t: tg } = useTranslation('guest');
  const change = useChangePassPrice();
  const errorText = useErrorText();
  const ids = { input: useId(), error: useId() };
  const [value, setValue] = useState(() => editable(price.priceCents, i18n.language));
  // The field shows the platform's value again when it changes, after a save or a refetch.
  const [shown, setShown] = useState(price.priceCents);
  if (shown !== price.priceCents) {
    setShown(price.priceCents);
    setValue(editable(price.priceCents, i18n.language));
  }
  const [invalid, setInvalid] = useState(false);
  const pass = tg(`passTypes.${price.passType}.name`);

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    onStart();
    const priceCents = parsePriceCents(value);
    setInvalid(priceCents === null);
    if (priceCents === null) return;
    change.mutate({ passType: price.passType, priceCents }, { onSuccess: onChanged });
  };

  const failed = invalid || change.isError;

  return (
    <div className="price-row">
      <dt>
        {pass}
        <span className="price-rule">{tg(`passTypes.${price.passType}.rule`)}</span>
      </dt>
      <dd>
        <form className="price-form" onSubmit={submit} noValidate>
          <label className="visually-hidden" htmlFor={ids.input}>
            {t('prices.label', { pass })}
          </label>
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
          <Button
            type="submit"
            busy={change.isPending}
            disabled={change.isPending}
            aria-label={t('prices.saveLabel', { pass })}
          >
            {t('prices.save')}
          </Button>
        </form>
        {failed && (
          <p id={ids.error} role="alert" className="form-error">
            {invalid
              ? t('prices.errors.invalid')
              : errorText(change.error, {
                  '400': 'hotel:prices.errors.invalid',
                  '403': 'hotel:prices.errors.forbidden',
                })}
          </p>
        )}
      </dd>
    </div>
  );
}
