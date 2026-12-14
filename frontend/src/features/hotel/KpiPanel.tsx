import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useKpis, useTechMetrics } from '../../backend/queries';
import type { HotelKpis, TechMetrics } from '../../backend/types';
import LoadError from '../../components/ui/LoadError';
import { EmptyState, Panel, Skeleton } from '../../components/ui/ui';
import { formatPercent, intlLocale } from '../../lib/format';
import { reportingMonths } from './reportingMonths';

// A month's four service indicators per hotel (RIA-122): utilization, availability against the
// SLA (the share of repairs closed within their deadline; Product Owner, RIA-127), trips per day
// and average time to repair. The manager chooses the month; last month at first (RIA-1151). A
// hotel manager sees their hotel; an admin, every hotel. The technical metrics (RIA-123) follow
// when the platform reports them.
export default function KpiPanel() {
  const { t } = useTranslation('hotel');
  const [months] = useState(() => reportingMonths(new Date()));
  const [currentMonth, lastMonth] = months;
  const [month, setMonth] = useState(lastMonth);
  const kpis = useKpis(month);
  const techMetrics = useTechMetrics();
  const data = kpis.data;
  // In the header of every state, so the choice stays, with its focus, while a month loads.
  const monthChoice = (
    <MonthChoice months={months} current={currentMonth} value={month} onChange={setMonth} />
  );

  if (kpis.isPending) {
    return (
      <Panel title={t('kpis.title')} titleId="kpi-title" actions={monthChoice}>
        <div aria-busy="true">
          <Skeleton width="100%" height={140} radius={12} />
        </div>
      </Panel>
    );
  }

  const kpisError = kpis.isError && (
    <LoadError message={t('kpis.loadError')} onRetry={() => void kpis.refetch()} />
  );

  if (!data) {
    if (kpisError) {
      return (
        <Panel title={t('kpis.title')} titleId="kpi-title" actions={monthChoice}>
          {kpisError}
        </Panel>
      );
    }
    return (
      <Panel title={t('kpis.title')} titleId="kpi-title" actions={monthChoice}>
        <EmptyState tone="note" title={t('kpis.unavailableTitle')}>
          {t('kpis.unavailableBody')}
        </EmptyState>
      </Panel>
    );
  }

  return (
    <Panel title={t('kpis.title')} titleId="kpi-title" actions={monthChoice}>
      {kpisError}
      {data.hotels.length === 0 ? (
        <EmptyState tone="note" title={t('kpis.noHotelsTitle')}>
          {t('kpis.noHotelsBody')}
        </EmptyState>
      ) : (
        <KpiTable month={data.month} current={currentMonth} hotels={data.hotels} />
      )}
      {techMetrics.isError && (
        <LoadError message={t('kpis.techLoadError')} onRetry={() => void techMetrics.refetch()} />
      )}
      {techMetrics.data && <TechMetricList metrics={techMetrics.data} />}
    </Panel>
  );
}

function MonthChoice({
  months,
  current,
  value,
  onChange,
}: {
  months: string[];
  current: string;
  value: string;
  onChange: (month: string) => void;
}) {
  const { t, i18n } = useTranslation('hotel');
  return (
    <label className="kpi-month">
      <span className="field-label">{t('kpis.month')}</span>
      <select className="input" value={value} onChange={(event) => onChange(event.target.value)}>
        {months.map((month) => (
          <option key={month} value={month}>
            {month === current
              ? t('kpis.soFar', { month: monthLabel(month, i18n.language) })
              : monthLabel(month, i18n.language)}
          </option>
        ))}
      </select>
    </label>
  );
}

// No trip started and no ticket was closed. Availability is not used: the backend reports 100 %
// when no ticket was closed (RIA-1131), so a mean repair time of 0 stands for "no closed ticket".
function hasNoData(hotels: HotelKpis[]): boolean {
  return hotels.every((hotel) => hotel.trips === 0 && hotel.avgHoursToRepair === 0);
}

function KpiTable({
  month,
  current,
  hotels,
}: {
  month: string;
  current: string;
  hotels: HotelKpis[];
}) {
  const { t, i18n } = useTranslation('hotel');
  const percent = (value: number) => formatPercent(value, i18n.language, 1);
  const decimal = (value: number) =>
    value.toLocaleString(intlLocale(i18n.language), {
      minimumFractionDigits: 1,
      maximumFractionDigits: 1,
    });

  const label = monthLabel(month, i18n.language);

  return (
    <div className="table-scroll">
      {hasNoData(hotels) && <p className="kpi-note">{t('kpis.noData')}</p>}
      <table className="kpi-table">
        <caption>{month === current ? t('kpis.soFar', { month: label }) : label}</caption>
        <thead>
          <tr>
            <th scope="col">{t('kpis.hotel')}</th>
            <th scope="col">{t('kpis.utilization')}</th>
            <th scope="col">{t('kpis.availability')}</th>
            <th scope="col">{t('kpis.tripsPerDay')}</th>
            <th scope="col">{t('kpis.repair')}</th>
          </tr>
        </thead>
        <tbody>
          {hotels.map((hotel) => (
            <tr key={hotel.hotelId}>
              <th scope="row">{hotel.hotelName}</th>
              <td className="num">{percent(hotel.utilizationPct)}</td>
              <td className="num">{percent(hotel.availabilityPct)}</td>
              <td className="num">{decimal(hotel.tripsPerDay)}</td>
              <td className="num">{t('kpis.hours', { value: decimal(hotel.avgHoursToRepair) })}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <p className="kpi-note">{t('kpis.availabilityNote')}</p>
    </div>
  );
}

function TechMetricList({ metrics }: { metrics: TechMetrics }) {
  const { t, i18n } = useTranslation('hotel');
  return (
    <dl className="tech-metrics">
      <div>
        <dt>{t('kpis.apiP95')}</dt>
        <dd className="num">{metrics.apiP95Ms} ms</dd>
      </div>
      <div>
        <dt>{t('kpis.errors')}</dt>
        <dd className="num">{formatPercent(metrics.errorRatePct, i18n.language, 1)}</dd>
      </div>
      <div>
        <dt>{t('kpis.telemetryLag')}</dt>
        <dd className="num">
          {t('kpis.seconds', {
            value: metrics.telemetryLagSeconds.toLocaleString(intlLocale(i18n.language)),
          })}
        </dd>
      </div>
    </dl>
  );
}

// "2026-10" as "October 2026" in the user's language; the month has no time zone.
function monthLabel(month: string, language: string): string {
  return new Intl.DateTimeFormat(intlLocale(language), {
    month: 'long',
    year: 'numeric',
    timeZone: 'UTC',
  }).format(new Date(`${month}-01T00:00:00Z`));
}
