import { useQueryClient } from '@tanstack/react-query';
import { useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useSearchParams } from 'react-router';
import { useBackend } from '../../backend/BackendContext';
import { isProblem, NetworkError } from '../../backend/problem';
import {
  keys,
  useAssignTicket,
  useMyTickets,
  useTechnicians,
  useTickets,
} from '../../backend/queries';
import type { Ticket } from '../../backend/types';
import { useShortcuts } from '../../lib/hooks';
import { useAuth } from '../auth/useAuth';
import { usePageCommands } from '../command/commands';
import { TicketError, type OpenedTicket, type OpenTicketRequest } from './api';
import OpenTicketForm from './OpenTicketForm';
import TicketList, { type TicketAssignment } from './TicketList';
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
  const [assigned, setAssigned] = useState<Record<string, string>>({});
  const [pendingTicketId, setPendingTicketId] = useState<string | null>(null);
  const [outcome, setOutcome] = useState<AssignOutcome | null>(null);
  const codeRef = useRef<HTMLInputElement>(null);

  const onAssign = (ticket: Ticket, technicianId: string) => {
    const name = technicians.data?.find((t) => t.id === technicianId)?.name ?? technicianId;
    setPendingTicketId(ticket.id);
    setOutcome(null);
    assign.mutate(
      { ticketId: ticket.id, technicianId },
      {
        onSuccess: () => {
          setAssigned((current) => ({ ...current, [ticket.id]: technicianId }));
          setOutcome({ kind: 'assigned', code: ticket.vehicleCode, name });
        },
        onError: (error) => setOutcome({ kind: 'refused', reason: assignErrorOf(error) }),
        onSettled: () => setPendingTicketId(null),
      },
    );
  };

  const assignment: TicketAssignment | undefined = canOpen
    ? {
        technicians: technicians.data,
        unavailable: technicians.isError,
        pendingTicketId,
        assigned,
        onAssign,
      }
    : undefined;

  const submit = async (_token: string, request: OpenTicketRequest): Promise<OpenedTicket> => {
    try {
      return await backend.openTicket(request);
    } catch (error) {
      throw asTicketError(error);
    }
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
            <TicketList
              tickets={mine.data}
              loading={mine.isPending}
              emptyTitle={t('list.mineEmptyTitle')}
              emptyBody={t('list.mineEmptyBody')}
            />
          </section>
        ) : (
          <section aria-label={t('list.title')} className="panel sq tickets-panel">
            {technicians.isError && (
              <p className="ticket-assign-note">{t('assign.listUnavailable')}</p>
            )}
            {outcome?.kind === 'assigned' && (
              <p role="status" className="ticket-assign-status">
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
    </div>
  );
}
