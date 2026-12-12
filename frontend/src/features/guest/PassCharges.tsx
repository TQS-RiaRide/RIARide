import { useTranslation } from 'react-i18next';
import type { PassRecord } from '../../backend/types';
import { formatDate, formatMoney } from '../../lib/format';

// What a pass cost, as two rows of the charges: its price, and its deposit with what happened to it
// (BR5). A closed pass stays listed (RIA-1140).
export default function PassCharges({ pass }: { pass: PassRecord }) {
  const { t, i18n } = useTranslation('guest');
  const money = (cents: number) => formatMoney(cents, pass.currency, i18n.language);
  const isHeld = pass.depositStatus === 'HELD';

  return (
    <>
      <li className="history-row">
        <span className="history-main">
          <span className="history-title">{t(`passTypes.${pass.passType}.name`)}</span>
          {pass.status === 'CLOSED' && (
            <span className="history-sub">
              {t('pass.status.CLOSED.title')}
              {pass.expiresAt && ` · ${formatDate(pass.expiresAt, i18n.language)}`}
            </span>
          )}
        </span>
        <span className="num history-value">{money(pass.priceCents)}</span>
      </li>
      <li className="history-row">
        <span className="history-main">
          <span className="history-title">{isHeld ? t('pass.deposit') : t('trips.deposit')}</span>
          <span className="history-sub">
            {t(`trips.depositStatus.${pass.depositStatus}`, {
              amount: money(pass.depositRefundedCents ?? 0),
            })}
          </span>
        </span>
        <span className="num history-value">{money(pass.depositCents)}</span>
      </li>
    </>
  );
}
