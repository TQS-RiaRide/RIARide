import { fireEvent, render, screen, within } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import type { Ticket } from '../../backend/types';
import i18n from '../../i18n';
import { formatDateTime } from '../../lib/format';
import { requirement } from '../../test/xray';
import TicketList, { slaTone, TICKETS_PAGE_SIZE, URGENT_HOURS } from './TicketList';

const NOW = Date.parse('2026-11-25T10:00:00Z');
const HOUR = 3_600_000;

function dueIn(ms: number): string {
  return new Date(NOW + ms).toISOString();
}

describe('slaTone', () => {
  it('is overdue once the deadline has passed', () => {
    expect(slaTone(dueIn(-1000), NOW)).toBe('overdue');
  });

  it('is urgent at the deadline itself', () => {
    expect(slaTone(dueIn(0), NOW)).toBe('urgent');
  });

  it('is urgent just under the urgent threshold', () => {
    expect(URGENT_HOURS).toBe(4);
    expect(slaTone(dueIn(URGENT_HOURS * HOUR - 1000), NOW)).toBe('urgent');
  });

  it('is ok at exactly the urgent threshold and beyond', () => {
    expect(slaTone(dueIn(URGENT_HOURS * HOUR), NOW)).toBe('ok');
    expect(slaTone(dueIn(24 * HOUR), NOW)).toBe('ok');
  });
});

// Synthetic tickets on fictional bikes EB-301, EB-302, ..., the n-th due n hours from now.
function tickets(count: number): Ticket[] {
  return Array.from({ length: count }, (_, i) => ({
    id: `t-${i + 1}`,
    vehicleCode: `EB-${301 + i}`,
    status: 'OPEN',
    description: `Fault ${i + 1}`,
    openedAt: new Date(Date.now() - HOUR).toISOString(),
    slaDueAt: new Date(Date.now() + (i + 1) * HOUR).toISOString(),
    vehicleStatus: 'MAINTENANCE',
    maintenancePending: false,
    outOfSla: false,
  }));
}

function shownCodes(): string[] {
  return screen.getAllByText(/^EB-3\d\d$/).map((element) => element.textContent ?? '');
}

describe('TicketList pagination', () => {
  beforeEach(async () => {
    await i18n.changeLanguage('en');
  });

  it('shows the first page of tickets, nearest SLA deadline first, with the range', () => {
    const list = tickets(20);
    render(<TicketList tickets={[...list].reverse()} loading={false} />);

    expect(TICKETS_PAGE_SIZE).toBe(8);
    expect(shownCodes()).toEqual(list.slice(0, 8).map((ticket) => ticket.vehicleCode));
    const nav = screen.getByRole('navigation', { name: 'Open tickets, pages' });
    expect(nav).toHaveTextContent('1–8 of 20');
    expect(screen.getByRole('button', { name: 'Page 1' })).toHaveAttribute('aria-current', 'page');
    expect(screen.getByRole('button', { name: 'Page 3' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Page 4' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Previous page' })).toBeDisabled();
  });

  it('moves to the next page of tickets', () => {
    render(<TicketList tickets={tickets(20)} loading={false} />);

    fireEvent.click(screen.getByRole('button', { name: 'Next page' }));

    expect(shownCodes()).toEqual([
      'EB-309',
      'EB-310',
      'EB-311',
      'EB-312',
      'EB-313',
      'EB-314',
      'EB-315',
      'EB-316',
    ]);
    expect(screen.getByText('9–16 of 20')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Page 2' })).toHaveAttribute('aria-current', 'page');
    expect(screen.getByRole('button', { name: 'Page 1' })).not.toHaveAttribute('aria-current');
  });

  it('shows the remaining tickets on the last page', () => {
    render(<TicketList tickets={tickets(20)} loading={false} />);

    fireEvent.click(screen.getByRole('button', { name: 'Page 3' }));

    expect(shownCodes()).toEqual(['EB-317', 'EB-318', 'EB-319', 'EB-320']);
    expect(screen.getByText('17–20 of 20')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Next page' })).toBeDisabled();
  });

  it('draws no pagination when the tickets fit on one page', () => {
    render(<TicketList tickets={tickets(TICKETS_PAGE_SIZE)} loading={false} />);

    expect(shownCodes()).toHaveLength(TICKETS_PAGE_SIZE);
    expect(screen.queryByRole('navigation')).not.toBeInTheDocument();
  });

  it('never pages the compact list of the fleet dashboard', () => {
    render(<TicketList tickets={tickets(20)} loading={false} compact />);

    expect(shownCodes()).toHaveLength(20);
    expect(screen.queryByRole('navigation')).not.toBeInTheDocument();
  });

  it('caps the compact list when limit is provided', () => {
    const list = tickets(20);
    render(<TicketList tickets={list} loading={false} compact limit={5} />);

    expect(shownCodes()).toEqual(list.slice(0, 5).map((ticket) => ticket.vehicleCode));
    expect(screen.queryByRole('navigation')).not.toBeInTheDocument();
  });

  it('separates the battery badge from the ticket description with a space', () => {
    const [first] = tickets(1);
    render(
      <TicketList
        tickets={[{ ...first, description: 'BATTERY: Battery fault', faultCode: 'BATTERY' }]}
        loading={false}
      />,
    );

    const row = screen.getByText('EB-301').closest('li');
    expect(row?.querySelector('.ticket-desc')?.textContent).toBe('BATTERY: Battery fault Battery');
  });
});

describe('TicketList out of SLA (RIA-95)', () => {
  requirement('RIA-95');

  const MARKED_AT = '2026-11-25T09:01:00Z';

  beforeEach(async () => {
    await i18n.changeLanguage('en');
  });

  function rowOf(code: string): HTMLElement {
    const row = screen.getByText(code).closest('li');
    if (!row) throw new Error(`No row for ${code}`);
    return row;
  }

  // The first ticket went past its deadline an hour ago and the platform marked it.
  function oneMarked(): Ticket[] {
    const [first, second] = tickets(2);
    return [
      {
        ...first,
        slaDueAt: new Date(Date.now() - HOUR).toISOString(),
        outOfSla: true,
        outOfSlaAt: MARKED_AT,
      },
      second,
    ];
  }

  // RIA-3831: the breach starts at the deadline, not when the SLA job got to mark the ticket.
  it('marks a ticket the platform marked as out of SLA, since its deadline', () => {
    const list = oneMarked();
    const deadline = list[0]?.slaDueAt ?? '';
    render(<TicketList tickets={list} loading={false} />);

    const row = rowOf('EB-301');
    expect(within(row).getByText('Out of SLA')).toBeInTheDocument();
    expect(
      within(row).getByText(`Out of SLA since ${formatDateTime(deadline, 'en')}`),
    ).toBeInTheDocument();
    expect(within(rowOf('EB-302')).queryByText('Out of SLA')).not.toBeInTheDocument();
  });

  it('shows the mark on the compact list of the fleet dashboard', () => {
    render(<TicketList tickets={oneMarked()} loading={false} compact />);

    expect(within(rowOf('EB-301')).getByText('Out of SLA')).toBeInTheDocument();
  });

  it('shows the mark in Portuguese', async () => {
    await i18n.changeLanguage('pt');
    render(<TicketList tickets={oneMarked()} loading={false} />);

    expect(within(rowOf('EB-301')).getByText('Fora do SLA')).toBeInTheDocument();
  });

  // Only the stored mark counts: the browser's clock may be wrong, and the job marks the ticket
  // within a minute of its deadline.
  it('does not mark a ticket past its deadline that the platform has not marked yet', () => {
    const [first] = tickets(1);
    render(
      <TicketList
        tickets={[{ ...first, slaDueAt: new Date(Date.now() - 1000).toISOString() }]}
        loading={false}
      />,
    );

    const row = rowOf('EB-301');
    expect(within(row).queryByText('Out of SLA')).not.toBeInTheDocument();
    expect(within(row).getByText(/late$/)).toBeInTheDocument();
  });
});
