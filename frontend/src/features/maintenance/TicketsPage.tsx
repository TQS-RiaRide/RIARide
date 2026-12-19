import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useSearchParams } from 'react-router';
import { useBackend } from '../../backend/BackendContext';
import { isProblem, NetworkError } from '../../backend/problem';
import {
  keys,
  useAssignTicket,
  useCloseTicket,
  useMyTickets,
  useSwapBattery,
  useTechnicians,
  useTickets,
} from '../../backend/queries';
import type { Ticket } from '../../backend/types';
import LoadError from '../../components/ui/LoadError';
import { useShortcuts } from '../../lib/hooks';
import { useAuth } from '../auth/useAuth';
import { usePageCommands } from '../command/commands';
import { isBikeState, TicketError, type OpenedTicket, type OpenTicketRequest } from './api';
import ClosedTickets from './ClosedTickets';
import CloseTicketDialog from './CloseTicketDialog';
import OpenTicketForm from './OpenTicketForm';
import TicketList, { type TicketAssignment, type TicketClosing } from './TicketList';
import './maintenance.css';

// The roles that may open a maintenance ticket (RIA-92) and assign one (RIA-93); the backend
// refuses the others.
const TICKET_OPENERS = ['OPERATOR', 'ADMIN'];

type AssignError =
  | 'notTechnician'
  | 'notOpen'
  | 'notFound'
  | 'unavailable'
  | 'sessionExpired'
  | 'forbidden'
  | 'unexpected';

// The reason an assignment was refused, in the words the page shows (RIA-93).
function assignErrorOf(error: unknown): AssignError {
  if (isProblem(error, 422)) return 'notTechnician';
  if (isProblem(error, 409)) return 'notOpen';
  if (isProblem(error, 404)) return 'notFound';
  if (isProblem(error, 503) || error instanceof NetworkError) return 'unavailable';
  if (isProblem(error, 401)) return 'sessionExpired';
  if (isProblem(error, 403)) return 'forbidden';
  return 'unexpected';
}

type AssignOutcome =
  { kind: 'assigned'; code: string; name: string } | { kind: 'refused'; reason: AssignError };

type CloseError =
  | 'notAssigned'
  | 'notOpen'
  | 'depositSettled'
  | 'notFound'
  | 'unavailable'
  | 'sessionExpired'
  | 'unexpected';

// The reason a close was refused, in the words the page shows (RIA-94, RIA-114). The texts never
// name the ticket's technician or id.
function closeErrorOf(error: unknown): CloseError {
  if (isProblem(error, 403)) return 'notAssigned';
  if (isProblem(error, 409) && error.title === 'Deposit already settled') return 'depositSettled';
  if (isProblem(error, 409)) return 'notOpen';
  if (isProblem(error, 404)) return 'notFound';
  if (isProblem(error, 503) || error instanceof NetworkError) return 'unavailable';
  if (isProblem(error, 401)) return 'sessionExpired';
  return 'unexpected';
}

type CloseOutcome =
  | { kind: 'closed'; code: string; available: boolean }
  | { kind: 'swapped'; code: string; available: boolean }
  | { kind: 'refused'; reason: CloseError }
  | { kind: 'swapRefused'; reason: CloseError };

// Maps the backend adapter's errors to the form's error kinds, so the form keeps one contract.
function asTicketError(error: unknown): TicketError {
  if (error instanceof TicketError) return error;
  if (isProblem(error, 400))
    return new TicketError(
      'invalid',
      error.fields.filter(
        (f): f is 'vehicleCode' | 'description' => f === 'vehicleCode' || f === 'description',
      ),
    );
  if (isProblem(error, 401)) return new TicketError('sessionExpired');
  if (isProblem(error, 403)) return new TicketError('forbidden');
  if (isProblem(error, 404)) return new TicketError('notFound');
  if (isProblem(error, 409)) return new TicketError('retired');
  if (error instanceof NetworkError) return new TicketError('unexpected');
  return new TicketError('unexpected');
}

export default function TicketsPage() {
  const { t } = useTranslation('maintenance');
  const { t: tw } = useTranslation('workspaces');
  const backend = useBackend();
  const client = useQueryClient();
  const { state } = useAuth();
  const [params] = useSearchParams();
  const roles = state.status === 'authenticated' ? state.user.roles : [];
  const canOpen = roles.some((role) => TICKET_OPENERS.includes(role));
  // A technician who cannot assign tickets sees the tickets assigned to them (RIA-93).
  const ownTicketsOnly = !canOpen && roles.includes('TECHNICIAN');
  const tickets = useTickets(!ownTicketsOnly);
  const mine = useMyTickets(ownTicketsOnly);
  const technicians = useTechnicians(canOpen);
  const assign = useAssignTicket();
  const [pendingTicketId, setPendingTicketId] = useState<string | null>(null);
  const [outcome, setOutcome] = useState<AssignOutcome | null>(null);
  const close = useCloseTicket();
  const swap = useSwapBattery();
  const [closingTicketId, setClosingTicketId] = useState<string | null>(null);
  const [closeOutcome, setCloseOutcome] = useState<CloseOutcome | null>(null);
  // The ticket whose close is being confirmed (RIA-1145). It is kept, with the note, after the
  // dialog closes: a failed close need not be written again.
  const [draft, setDraft] = useState<{
    ticket: Ticket;
    note: string;
    damageAttributed: boolean;
  } | null>(null);
  const [confirming, setConfirming] = useState(false);
  // The battery ticket whose swap is being confirmed (RIA-3822).
  const [swapDraft, setSwapDraft] = useState<{ ticket: Ticket; note: string } | null>(null);
  const [confirmingSwap, setConfirmingSwap] = useState(false);
  // The close button that opened the dialog is disabled and then gone, so the outcome takes focus.
  const outcomeRef = useRef<HTMLParagraphElement>(null);
  useEffect(() => outcomeRef.current?.focus(), [closeOutcome]);
  const codeRef = useRef<HTMLInputElement>(null);

  const onAssign = (ticket: Ticket, technicianId: string) => {
    const name = technicians.data?.find((t) => t.id === technicianId)?.name ?? technicianId;
    setPendingTicketId(ticket.id);
    setOutcome(null);
    assign.mutate(
      { ticketId: ticket.id, technicianId },
      {
        onSuccess: () => {
          setOutcome({ kind: 'assigned', code: ticket.vehicleCode, name });
        },
        onError: (error) => setOutcome({ kind: 'refused', reason: assignErrorOf(error) }),
        onSettled: () => setPendingTicketId(null),
      },
    );
  };

  const onClose = (ticket: Ticket) => {
    setDraft((previous) => ({
      ticket,
      note: previous?.ticket.id === ticket.id ? previous.note : '',
      damageAttributed: previous?.ticket.id === ticket.id && previous.damageAttributed,
    }));
    setConfirming(true);
  };

  const confirmClose = () => {
    setConfirming(false);
    // One close at a time: the buttons are disabled until the answer, but a fast second click may
    // arrive before React renders them. A second mutate would also replace the first one's
    // callbacks, so its answer would never be shown.
    if (!draft || closingTicketId !== null) return;
    const { ticket, note, damageAttributed } = draft;
    setClosingTicketId(ticket.id);
    setCloseOutcome(null);
    close.mutate(
      {
        ticketId: ticket.id,
        note: note.trim() || undefined,
        ...(damageAttributed ? { damageAttributedToGuest: true } : {}),
      },
      {
        onSuccess: (closed) => {
          setCloseOutcome({
            kind: 'closed',
            code: closed.vehicleCode,
            available: closed.vehicleStatus === 'AVAILABLE',
          });
        },
        onError: (error) => {
          const reason = closeErrorOf(error);
          if (reason === 'depositSettled') {
            setDraft((previous) =>
              previous?.ticket.id === ticket.id
                ? { ...previous, damageAttributed: false }
                : previous,
            );
          }
          setCloseOutcome({ kind: 'refused', reason });
        },
        onSettled: () => setClosingTicketId(null),
      },
    );
  };

  const onSwapBattery = (ticket: Ticket) => {
    setSwapDraft((previous) => ({
      ticket,
      note: previous?.ticket.id === ticket.id ? previous.note : '',
    }));
    setConfirmingSwap(true);
  };

  const confirmSwapBattery = () => {
    setConfirmingSwap(false);
    if (!swapDraft || closingTicketId !== null) return;
    const { ticket, note } = swapDraft;
    setClosingTicketId(ticket.id);
    setCloseOutcome(null);
    swap.mutate(
      { ticketId: ticket.id, note: note.trim() || undefined },
      {
        onSuccess: (closed) => {
          setCloseOutcome({
            kind: 'swapped',
            code: closed.vehicleCode,
            available: closed.vehicleStatus === 'AVAILABLE',
          });
        },
        onError: (error) => setCloseOutcome({ kind: 'swapRefused', reason: closeErrorOf(error) }),
        onSettled: () => setClosingTicketId(null),
      },
    );
  };

  const closing: TicketClosing = { pendingTicketId: closingTicketId, onClose, onSwapBattery };

  const assignment: TicketAssignment | undefined = canOpen
    ? {
        technicians: technicians.data,
        unavailable: technicians.isError,
        pendingTicketId,
        onAssign,
      }
    : undefined;

  const submit = async (_token: string, request: OpenTicketRequest): Promise<OpenedTicket> => {
    let opened;
    try {
      opened = await backend.openTicket(request);
    } catch (error) {
      throw asTicketError(error);
    }
    // A ticket just opened leaves its bike in maintenance or on its trip (RIA-92); a closed
    // ticket's states (RIA-94) cannot answer this request.
    const { vehicleStatus } = opened;
    if (!isBikeState(vehicleStatus)) throw new TicketError('unexpected');
    return { ...opened, vehicleStatus };
  };

  // The form says the ticket was opened in its own status line; this only refreshes the lists.
  const onOpened = () => {
    void client.invalidateQueries({ queryKey: keys.tickets });
    void client.invalidateQueries({ queryKey: keys.fleet });
  };

  useShortcuts(canOpen ? [{ keys: 't', run: () => codeRef.current?.focus() }] : [], canOpen);
  usePageCommands(
    'tickets',
    canOpen
      ? [
          {
            id: 'open-ticket',
            label: t('openTicket.heading'),
            shortcut: 't',
            run: () => codeRef.current?.focus(),
          },
        ]
      : [],
  );

  return (
    <div className="tickets-page">
      <header className="page-head">
        <div>
          <h1 className="page-title display">{tw('MAINTENANCE_TICKETS.title')}</h1>
        </div>
      </header>
      <div className={canOpen ? 'tickets-layout' : 'page-grid'}>
        {/* The h1 already names the list, so the panel has no visible heading of its own. */}
        {ownTicketsOnly ? (
          <section aria-label={t('list.mineTitle')} className="panel sq tickets-panel">
            {closeOutcome?.kind === 'closed' && (
              <p
                ref={outcomeRef}
                tabIndex={-1}
                role="status"
                className="form-success ticket-assign-status"
              >
                {t('close.closed', { code: closeOutcome.code })}
                {closeOutcome.available && ` ${t('close.available')}`}
              </p>
            )}
            {closeOutcome?.kind === 'swapped' && (
              <p
                ref={outcomeRef}
                tabIndex={-1}
                role="status"
                className="form-success ticket-assign-status"
              >
                {t('batterySwap.swapped', { code: closeOutcome.code })}
                {closeOutcome.available && ` ${t('close.available')}`}
              </p>
            )}
            {closeOutcome?.kind === 'refused' && (
              <p ref={outcomeRef} tabIndex={-1} role="alert" className="ticket-assign-error">
                {t(`close.errors.${closeOutcome.reason}`)}
              </p>
            )}
            {closeOutcome?.kind === 'swapRefused' && (
              <p ref={outcomeRef} tabIndex={-1} role="alert" className="ticket-assign-error">
                {t(`batterySwap.errors.${closeOutcome.reason}`)}
              </p>
            )}
            <TicketList
              tickets={mine.data}
              loading={mine.isPending}
              retryLoad={mine.isError ? () => void mine.refetch() : undefined}
              closing={closing}
              emptyTitle={t('list.mineEmptyTitle')}
              emptyBody={t('list.mineEmptyBody')}
            />
          </section>
        ) : (
          <section aria-label={t('list.title')} className="panel sq tickets-panel">
            {technicians.isError && (
              <LoadError
                message={t('assign.listUnavailable')}
                onRetry={() => void technicians.refetch()}
              />
            )}
            {outcome?.kind === 'assigned' && (
              <p role="status" className="form-success ticket-assign-status">
                {t('assign.assigned', { code: outcome.code, name: outcome.name })}
              </p>
            )}
            {outcome?.kind === 'refused' && (
              <p role="alert" className="ticket-assign-error">
                {t(`assign.errors.${outcome.reason}`)}
              </p>
            )}
            <TicketList
              tickets={tickets.data}
              loading={tickets.isPending}
              retryLoad={tickets.isError ? () => void tickets.refetch() : undefined}
              assignment={assignment}
            />
          </section>
        )}
        {canOpen && (
          <OpenTicketForm
            getToken={async () => ''}
            submit={submit}
            initialCode={params.get('code') ?? ''}
            onOpened={onOpened}
            codeRef={codeRef}
          />
        )}
      </div>
      <ClosedTickets own={ownTicketsOnly} />
      {/* Always mounted, closed until asked: a sheet mounted already open would close at once in
          development, where effects run twice (useBackToClose). */}
      <CloseTicketDialog
        open={confirming}
        vehicleCode={draft?.ticket.vehicleCode ?? ''}
        note={draft?.note ?? ''}
        linkedToGuest={draft?.ticket.linkedToGuest === true}
        damageAttributed={draft?.damageAttributed ?? false}
        onNoteChange={(note) => setDraft((previous) => previous && { ...previous, note })}
        onDamageChange={(damageAttributed) =>
          setDraft((previous) => previous && { ...previous, damageAttributed })
        }
        onCancel={() => setConfirming(false)}
        onConfirm={confirmClose}
      />
      <CloseTicketDialog
        action="batterySwap"
        open={confirmingSwap}
        vehicleCode={swapDraft?.ticket.vehicleCode ?? ''}
        note={swapDraft?.note ?? ''}
        onNoteChange={(note) => setSwapDraft((previous) => previous && { ...previous, note })}
        onCancel={() => setConfirmingSwap(false)}
        onConfirm={confirmSwapBattery}
      />
    </div>
  );
}
