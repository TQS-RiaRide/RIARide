import { useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useClosedTickets } from '../../backend/queries';
import type { Ticket } from '../../backend/types';
import LoadError from '../../components/ui/LoadError';
import Pagination from '../../components/ui/Pagination';
import { Button, EmptyState, Skeleton } from '../../components/ui/ui';
import { formatDateTime } from '../../lib/format';
import { usePagination } from '../../lib/pagination';
import { TICKETS_PAGE_SIZE } from './TicketList';

interface ClosedTicketsProps {
  /** Only the logged-in technician's tickets; otherwise every one. */
  own: boolean;
}

// The closed tickets with their close date and resolution note, the last one closed first
// (RIA-1145). Hidden, and not read, until asked for.
export default function ClosedTickets({ own }: ClosedTicketsProps) {
  const { t } = useTranslation('maintenance');
  const [shown, setShown] = useState(false);
  const regionId = useId();

  return (
    <div className="ticket-history">
      <Button
        aria-expanded={shown}
        aria-controls={shown ? regionId : undefined}
        onClick={() => setShown(!shown)}
      >
        {shown ? t('history.hide') : t('history.show')}
      </Button>
      {shown && <ClosedTicketList id={regionId} own={own} />}
    </div>
  );
}

function ClosedTicketList({ id, own }: ClosedTicketsProps & { id: string }) {
  const { t } = useTranslation('maintenance');
  const closed = useClosedTickets(own);
  const tickets = closed.data ?? [];
  const page = usePagination(tickets, TICKETS_PAGE_SIZE);

  return (
    <section id={id} aria-label={t('history.title')} className="panel sq tickets-panel">
      {closed.isError && (
        <LoadError message={t('history.loadError')} onRetry={() => void closed.refetch()} />
      )}
      <ul className="tickets" aria-busy={closed.isPending}>
        {closed.isPending && (
          <li className="ticket" aria-hidden="true">
            <Skeleton width={56} height={14} />
            <Skeleton width="60%" height={12} />
            <Skeleton width={70} height={12} />
          </li>
        )}
        {closed.isSuccess && tickets.length === 0 && (
          <li>
            <EmptyState title={t('history.emptyTitle')}>{t('history.emptyBody')}</EmptyState>
          </li>
        )}
        {page.items.map((ticket) => (
          <ClosedTicket key={ticket.id} ticket={ticket} />
        ))}
      </ul>
      <Pagination
        page={page.page}
        total={tickets.length}
        pageSize={TICKETS_PAGE_SIZE}
        onChange={page.setPage}
        label={t('history.title')}
      />
    </section>
  );
}

function ClosedTicket({ ticket }: { ticket: Ticket }) {
  const { t, i18n } = useTranslation('maintenance');
  return (
    <li className="ticket ticket-closed">
      <span className="num ticket-code">{ticket.vehicleCode}</span>
      <span className="ticket-main">
        <span className="ticket-desc">
          {ticket.description}
          {ticket.batterySwapped && (
            <span className="ticket-battery-badge">{t('history.batterySwapped')}</span>
          )}
        </span>
        <span className="ticket-sub ticket-note">
          {ticket.resolutionNote ?? t('history.noNote')}
        </span>
      </span>
      {ticket.resolvedAt && (
        <span className="num ticket-due">
          {t('history.closedOn', { date: formatDateTime(ticket.resolvedAt, i18n.language) })}
        </span>
      )}
    </li>
  );
}
