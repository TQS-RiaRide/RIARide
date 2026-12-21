import { useTranslation } from 'react-i18next';
import type { Technician, Ticket } from '../../backend/types';
import { EmptyState, Skeleton } from '../../components/ui/ui';
import { formatDateTime, formatDuration } from '../../lib/format';
import { useNow } from '../../lib/hooks';
import LoadError from '../../components/ui/LoadError';
import Pagination from '../../components/ui/Pagination';
import { usePagination } from '../../lib/pagination';

/** Under this many hours to the SLA deadline a ticket is urgent. */
export const URGENT_HOURS = 4;

export const TICKETS_PAGE_SIZE = 8;
export const FLEET_TICKETS_LIMIT = 10;

/** Lets operators and admins give each ticket to a technician (RIA-93). */
export interface TicketAssignment {
  /** Undefined while the list loads. */
  technicians: Technician[] | undefined;
  /** The technicians cannot be listed, so no ticket can be assigned. */
  unavailable: boolean;
  /** The ticket being assigned right now, whose control waits for the answer. */
  pendingTicketId: string | null;
  onAssign: (ticket: Ticket, technicianId: string) => void;
}

/** Lets the technician close each of their own tickets or record a battery swap (RIA-94, RIA-3822). */
export interface TicketClosing {
  /** The ticket being closed or swapped right now; every button waits for its answer. */
  pendingTicketId: string | null;
  onClose: (ticket: Ticket) => void;
  onSwapBattery?: (ticket: Ticket) => void;
}

interface TicketListProps {
  tickets: Ticket[] | undefined;
  loading: boolean;
  compact?: boolean;
  /** Maximum rows rendered in compact mode; omitted shows every ticket. */
  limit?: number;
  assignment?: TicketAssignment;
  closing?: TicketClosing;
  emptyTitle?: string;
  emptyBody?: string;
  /** Given when the tickets could not be loaded (RIA-1138). */
  retryLoad?: () => void;
}

export function slaTone(dueAt: string, now: number): 'overdue' | 'urgent' | 'ok' {
  const hours = (Date.parse(dueAt) - now) / 3_600_000;
  if (hours < 0) return 'overdue';
  if (hours < URGENT_HOURS) return 'urgent';
  return 'ok';
}

// Open tickets, nearest SLA deadline first, with the time left counting down.
export default function TicketList({
  tickets,
  loading,
  compact = false,
  limit,
  assignment,
  closing,
  emptyTitle,
  emptyBody,
  retryLoad,
}: TicketListProps) {
  const { t, i18n } = useTranslation('maintenance');
  const now = useNow(30_000);
  const sorted = [...(tickets ?? [])].sort((a, b) => a.slaDueAt.localeCompare(b.slaDueAt));
  // The dashboard's compact list shows nearest deadlines in a scrolling box (optionally capped);
  // the full list pages.
  const pageSize = compact
    ? Math.max(limit !== undefined ? Math.min(sorted.length, limit) : sorted.length, 1)
    : TICKETS_PAGE_SIZE;
  const page = usePagination(sorted, pageSize);

  return (
    <>
      {retryLoad && <LoadError message={t('list.loadError')} onRetry={retryLoad} />}
      <ul className={`tickets ${compact ? 'tickets-compact' : ''}`} aria-busy={loading}>
        {loading &&
          [0, 1, 2].map((i) => (
            <li key={i} className="ticket" aria-hidden="true">
              <Skeleton width={56} height={14} />
              <Skeleton width="60%" height={12} />
              <Skeleton width={70} height={12} />
            </li>
          ))}
        {!loading && !retryLoad && sorted.length === 0 && (
          <li>
            <EmptyState title={emptyTitle ?? t('list.emptyTitle')}>
              {emptyBody ?? t('list.emptyBody')}
            </EmptyState>
          </li>
        )}
        {page.items.map((ticket) => {
          const tone = slaTone(ticket.slaDueAt, now);
          const minutes = (Date.parse(ticket.slaDueAt) - now) / 60_000;
          return (
            <li key={ticket.id} className={`ticket ticket-${tone}`}>
              <span className="num ticket-code">{ticket.vehicleCode}</span>
              <span className="ticket-main">
                <span className="ticket-desc">
                  {ticket.description}
                  {ticket.faultCode === 'BATTERY' && (
                    <>
                      {' '}
                      <span className="ticket-battery-badge">{t('list.batteryBadge')}</span>
                    </>
                  )}
                </span>
                {(!compact || ticket.outOfSla) && (
                  <span className="ticket-meta">
                    {!compact && (
                      <span className="ticket-sub">
                        {ticket.hubName ? t('list.hub', { hub: ticket.hubName }) : t('list.noHub')}
                      </span>
                    )}
                    {!compact && ticket.maintenancePending && (
                      <span className="ticket-sub">{t('pending')}</span>
                    )}
                    {ticket.outOfSla && (
                      <OutOfSlaBadge since={ticket.outOfSla ? ticket.slaDueAt : undefined} />
                    )}
                  </span>
                )}
              </span>
              {assignment && !compact && <AssignSelect ticket={ticket} assignment={assignment} />}
              {closing && !compact && (
                <div className="ticket-actions">
                  {ticket.faultCode === 'BATTERY' && closing.onSwapBattery && (
                    <SwapBatteryButton ticket={ticket} closing={closing} />
                  )}
                  <CloseButton ticket={ticket} closing={closing} />
                </div>
              )}
              <span className="num ticket-due">
                {tone === 'overdue'
                  ? t('list.overdue', { time: formatDuration(-minutes, i18n.language) })
                  : t('list.left', { time: formatDuration(minutes, i18n.language) })}
              </span>
            </li>
          );
        })}
      </ul>
      {!compact && (
        <Pagination
          page={page.page}
          total={sorted.length}
          pageSize={TICKETS_PAGE_SIZE}
          onChange={page.setPage}
          label={t('list.title')}
        />
      )}
    </>
  );
}

// The mark the platform stored once the ticket went past its SLA deadline (RIA-95). Only the stored
// mark counts, never the browser's clock. The breach starts at the deadline, not at the moment the
// SLA job marked it (RIA-3831); screen readers hear that time.
function OutOfSlaBadge({ since }: { since: string | undefined }) {
  const { t, i18n } = useTranslation('maintenance');
  return (
    <span className="ticket-out-of-sla">
      <span aria-hidden={since ? true : undefined}>{t('list.outOfSla')}</span>
      {since && (
        <span className="visually-hidden">
          {t('list.outOfSlaSince', { time: formatDateTime(since, i18n.language) })}
        </span>
      )}
    </span>
  );
}

function AssignSelect({ ticket, assignment }: { ticket: Ticket; assignment: TicketAssignment }) {
  const { t } = useTranslation('maintenance');
  const current = ticket.technicianId ?? '';
  // Someone no longer listed (disabled, role removed, or a role Keycloak cannot list) still shows.
  const unlisted =
    current !== '' &&
    !!assignment.technicians &&
    !assignment.technicians.some((t) => t.id === current);
  const pending = assignment.pendingTicketId === ticket.id;
  return (
    <select
      className="input sq ticket-assign"
      aria-label={t('assign.label', { code: ticket.vehicleCode })}
      value={current}
      disabled={assignment.unavailable || !assignment.technicians || pending}
      aria-busy={pending}
      onChange={(event) => {
        if (event.target.value && event.target.value !== current) {
          assignment.onAssign(ticket, event.target.value);
        }
      }}
    >
      {/* No way back to nobody: a ticket is reassigned, never unassigned. */}
      <option value="" disabled>
        {t('assign.unassigned')}
      </option>
      {unlisted && (
        <option value={current} disabled>
          {t('assign.notListed')}
        </option>
      )}
      {assignment.technicians?.map((technician) => (
        <option key={technician.id} value={technician.id}>
          {technician.name}
        </option>
      ))}
    </select>
  );
}

function SwapBatteryButton({ ticket, closing }: { ticket: Ticket; closing: TicketClosing }) {
  const { t } = useTranslation('maintenance');
  const pending = closing.pendingTicketId === ticket.id;
  return (
    <button
      type="button"
      className="btn btn-sm btn-primary ticket-swap-battery"
      aria-label={t('batterySwap.label', { code: ticket.vehicleCode })}
      disabled={closing.pendingTicketId !== null}
      aria-busy={pending}
      onClick={() => {
        closing.onSwapBattery?.(ticket);
      }}
    >
      {pending ? t('batterySwap.sending') : t('batterySwap.action')}
    </button>
  );
}

function CloseButton({ ticket, closing }: { ticket: Ticket; closing: TicketClosing }) {
  const { t } = useTranslation('maintenance');
  const pending = closing.pendingTicketId === ticket.id;
  return (
    <button
      type="button"
      className="btn btn-sm btn-secondary ticket-close"
      aria-label={t('close.label', { code: ticket.vehicleCode })}
      // One close at a time, so the answer the page shows is always the one of the ticket closed.
      disabled={closing.pendingTicketId !== null}
      aria-busy={pending}
      onClick={() => {
        closing.onClose(ticket);
      }}
    >
      {pending ? t('close.sending') : t('close.action')}
    </button>
  );
}
