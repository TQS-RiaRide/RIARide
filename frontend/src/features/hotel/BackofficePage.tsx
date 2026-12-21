import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useSearchParams } from 'react-router';
import { HOTELS } from '../../backend/hotels';
import { useStays } from '../../backend/queries';
import type { Stay } from '../../backend/types';
import LoadError from '../../components/ui/LoadError';
import { Button, EmptyState, Panel, Skeleton } from '../../components/ui/ui';
import { formatDay, todayInVilaRia } from '../../lib/format';
import KpiPanel from './KpiPanel';
import HubCapacityPanel from './HubCapacityPanel';
import PassPricesPanel from './PassPricesPanel';
import UsageRulesPanel from './UsageRulesPanel';
import RoutesPanel from './RoutesPanel';
import RegisterStayForm from './RegisterStayForm';
import { stayChangeFor, type StayChange } from './stayChange';
import StayChangeSheet from './StayChangeSheet';
import { asHotelTab } from './hotelTabs';
import './hotel.css';
import Pagination from '../../components/ui/Pagination';
import { usePagination } from '../../lib/pagination';

// The hotel group's backoffice (scenario 3): sections are navigated from the sidebar
// (stays, service indicators, suggested routes, and settings).
export const STAYS_PAGE_SIZE = 6;

export default function BackofficePage() {
  const { t, i18n } = useTranslation('hotel');
  const [params] = useSearchParams();
  const activeTab = asHotelTab(params.get('tab'));
  const stays = useStays();
  const hotelName = (id: string) => HOTELS.find((h) => h.id === id)?.name ?? '—';
  const staysPage = usePagination(stays.data ?? [], STAYS_PAGE_SIZE);
  const today = todayInVilaRia();
  // The change being confirmed stays set while its sheet closes.
  const [asked, setAsked] = useState<{ stay: Stay; change: StayChange } | null>(null);
  const [confirming, setConfirming] = useState(false);
  const [done, setDone] = useState<{ name: string; change: StayChange } | null>(null);

  return (
    <div className="hotel-page">
      <header className="page-head">
        <div>
          <h1 className="page-title display">{t('title')}</h1>
        </div>
      </header>

      {activeTab === 'stays' && (
        <div className="hotel-section">
          <div className="hotel-layout">
            <RegisterStayForm />
            <Panel title={t('stays.title')} titleId="stays-title">
              {stays.isError && (
                <LoadError message={t('stays.loadError')} onRetry={() => void stays.refetch()} />
              )}
              <ul className="stays" aria-busy={stays.isPending}>
                {stays.isPending &&
                  [0, 1, 2].map((i) => (
                    <li key={i} className="stay-row" aria-hidden="true">
                      <Skeleton width={140} height={14} />
                      <Skeleton width={90} height={14} />
                    </li>
                  ))}
                {stays.isSuccess && stays.data.length === 0 && (
                  <li>
                    <EmptyState title={t('stays.emptyTitle')} />
                  </li>
                )}
                {staysPage.items.map((stay) => {
                  const change = stayChangeFor(stay, today);
                  return (
                    <li key={stay.id} className="stay-row">
                      <span className="stay-main">
                        <span className="stay-name">{stay.guestName}</span>
                        <span className="stay-sub">
                          {hotelName(stay.hotelId)} · {formatDay(stay.checkIn, i18n.language)} →{' '}
                          {formatDay(stay.checkOut, i18n.language)}
                        </span>
                      </span>
                      <span className="stay-side">
                        <span className="num stay-code-small">{stay.stayCode}</span>
                        {change && (
                          <Button
                            variant="ghost"
                            size="sm"
                            className="hit-slop"
                            aria-label={t(`stays.${change}.label`, { name: stay.guestName })}
                            onClick={() => {
                              setAsked({ stay, change });
                              setConfirming(true);
                              setDone(null);
                            }}
                          >
                            {t(`stays.${change}.action`)}
                          </Button>
                        )}
                      </span>
                    </li>
                  );
                })}
              </ul>
              <p role="status" className="stay-done">
                {done && t(`stays.${done.change}.done`, { name: done.name })}
              </p>
              <Pagination
                page={staysPage.page}
                total={staysPage.total}
                pageSize={STAYS_PAGE_SIZE}
                onChange={staysPage.setPage}
                label={t('stays.title')}
              />
            </Panel>
          </div>

          <StayChangeSheet
            asked={asked}
            open={confirming}
            onOpenChange={setConfirming}
            onDone={() => {
              setConfirming(false);
              if (asked) setDone({ name: asked.stay.guestName, change: asked.change });
            }}
          />
        </div>
      )}

      {activeTab === 'kpis' && (
        <div className="hotel-section">
          <KpiPanel />
        </div>
      )}

      {activeTab === 'routes' && (
        <div className="hotel-section">
          <RoutesPanel />
        </div>
      )}

      {activeTab === 'settings' && (
        <div className="hotel-section hotel-settings-grid">
          <PassPricesPanel />
          <UsageRulesPanel />
          <HubCapacityPanel />
        </div>
      )}
    </div>
  );
}
