import { fireEvent, screen, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { DEMO_KPIS } from '../../backend/demoData';
import type { Kpis } from '../../backend/types';
import i18n from '../../i18n';
import { renderApp } from '../../testing/renderApp';
import { requirement } from '../../test/xray';

// Last month's four service indicators per hotel (RIA-122), with the Product Owner's definitions
// (RIA-127), and the technical metrics (RIA-123).

beforeEach(async () => {
  // Only the date is faked: October 2026, the sample data's month, is "last month".
  vi.useFakeTimers({ toFake: ['Date'] });
  vi.setSystemTime(new Date('2026-11-15T12:00:00Z'));
  await i18n.changeLanguage('en');
});

afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
  window.localStorage.clear();
});

function withKpis(kpis: Kpis | null, techMetrics: Backend['techMetrics'] | null = null): Backend {
  const demo = createDemoBackend({ latencyMs: 0 });
  return {
    ...demo,
    kpis: async () => kpis,
    techMetrics: techMetrics ?? demo.techMetrics,
  };
}

async function kpiPanel(backend?: Backend) {
  await renderApp({ path: '/hotel?tab=kpis', user: 'manager', backend });
  return screen.findByRole('region', { name: 'Service indicators' });
}

function rowOf(panel: HTMLElement, hotel: string) {
  return within(panel).getByRole('row', { name: new RegExp(hotel) });
}

describe('KpiPanel', () => {
  it('shows the four indicators of last month for each hotel', async () => {
    const panel = await kpiPanel();

    expect(await within(panel).findByRole('table', { name: 'October 2026' })).toBeInTheDocument();
    for (const header of [
      'Hotel',
      'Utilization',
      'Availability against the SLA',
      'Trips per day',
      'Average time to repair',
    ]) {
      expect(within(panel).getByRole('columnheader', { name: header })).toBeInTheDocument();
    }
    const centro = rowOf(panel, 'Marés Centro');
    expect(centro).toHaveTextContent('38.0%');
    expect(centro).toHaveTextContent('97.4%');
    expect(centro).toHaveTextContent('58.2');
    expect(centro).toHaveTextContent('14.0 h');
  });

  it('explains that availability is the share of repairs closed within their deadline', async () => {
    const panel = await kpiPanel();

    expect(await within(panel).findByRole('table')).toBeInTheDocument();
    expect(
      within(panel).getByText(
        'Availability against the SLA: share of the tickets closed in the month shown within their 24-hour deadline (100 % if none was closed).',
      ),
    ).toBeInTheDocument();
    expect(within(panel).queryByText(/Below the SLA/)).not.toBeInTheDocument();
  });

  it('shows zeros for a month with no activity', async () => {
    const panel = await kpiPanel(
      withKpis({
        month: '2026-10',
        hotels: [
          {
            hotelId: 'h-praia',
            hotelName: 'Marés Praia',
            trips: 0,
            utilizationPct: 0,
            availabilityPct: 100,
            tripsPerDay: 0,
            avgHoursToRepair: 0,
          },
        ],
      }),
    );

    const praia = await within(panel).findByRole('row', { name: /Marés Praia/ });
    expect(praia).toHaveTextContent('0.0%');
    expect(praia).toHaveTextContent('0.0 h');
  });

  it('says so when the manager has no hotel to show', async () => {
    const panel = await kpiPanel(withKpis({ month: '2026-10', hotels: [] }));

    expect(await within(panel).findByText('No hotel to show')).toBeInTheDocument();
  });

  it('shows the technical metrics when the platform reports them', async () => {
    const panel = await kpiPanel();

    expect(await within(panel).findByText('182 ms')).toBeInTheDocument();
    expect(within(panel).getByText('0.3%')).toBeInTheDocument();
    expect(within(panel).getByText('1.4 s')).toBeInTheDocument();
  });

  it('leaves the technical metrics out when the platform has none', async () => {
    const panel = await kpiPanel(withKpis(DEMO_KPIS, async () => null));

    expect(await within(panel).findByRole('table')).toBeInTheDocument();
    expect(within(panel).queryByText('API latency, p95')).not.toBeInTheDocument();
  });

  it('says the indicators are not available when the platform cannot compute them', async () => {
    const panel = await kpiPanel(withKpis(null));

    expect(
      await within(panel).findByText('The indicators are not available yet'),
    ).toBeInTheDocument();
  });
});

// The manager chooses the month (RIA-1151): past months and the current one, last month by default.
describe('KpiPanel month', () => {
  requirement('RIA-1151');

  const idle = {
    hotelId: 'h-praia',
    hotelName: 'Marés Praia',
    trips: 0,
    utilizationPct: 0,
    availabilityPct: 100,
    tripsPerDay: 0,
    avgHoursToRepair: 0,
  };

  // Answers for the month asked: September has no data, the other months have 12 trips.
  function perMonth() {
    return vi.fn<Backend['kpis']>(async (month = '2026-10') => ({
      month,
      hotels: [month === '2026-09' ? idle : { ...idle, trips: 12, tripsPerDay: 0.4 }],
    }));
  }

  async function panelWith(kpis: Backend['kpis'], name = 'Service indicators') {
    const backend = { ...createDemoBackend({ latencyMs: 0 }), kpis };
    await renderApp({ path: '/hotel?tab=kpis', user: 'manager', backend });
    return screen.findByRole('region', { name });
  }

  function choice(panel: HTMLElement, name = 'Month') {
    return within(panel).getByRole('combobox', { name });
  }

  function choose(panel: HTMLElement, month: string) {
    fireEvent.change(choice(panel), { target: { value: month } });
  }

  function options(panel: HTMLElement) {
    return within(panel)
      .getAllByRole('option')
      .map((option) => option.textContent);
  }

  it('offers the current month and the twelve before it, with last month selected', async () => {
    const kpis = perMonth();
    const panel = await panelWith(kpis);

    expect(choice(panel)).toHaveValue('2026-10');
    expect(options(panel)).toHaveLength(13);
    expect(options(panel).slice(0, 2)).toEqual(['November 2026 (so far)', 'October 2026']);
    expect(options(panel).at(-1)).toBe('November 2025');
    expect(kpis).toHaveBeenCalledWith('2026-10');
  });

  it('shows the month the manager chooses and keeps the focus on the choice', async () => {
    const kpis = perMonth();
    const panel = await panelWith(kpis);
    const select = choice(panel);
    select.focus();

    choose(panel, '2026-08');

    expect(await within(panel).findByRole('table', { name: 'August 2026' })).toBeInTheDocument();
    expect(kpis).toHaveBeenLastCalledWith('2026-08');
    expect(select).toHaveFocus();
  });

  it('marks the figures of the current month as so far', async () => {
    const panel = await panelWith(perMonth());

    choose(panel, '2026-11');

    expect(
      await within(panel).findByRole('table', { name: 'November 2026 (so far)' }),
    ).toBeInTheDocument();
  });

  it('says so when the month has no data', async () => {
    const panel = await panelWith(perMonth());
    const note = 'There is no data for this month: no trips and no closed tickets.';
    expect(await within(panel).findByRole('table')).toBeInTheDocument();
    expect(within(panel).queryByText(note)).not.toBeInTheDocument();

    choose(panel, '2026-09');

    expect(await within(panel).findByText(note)).toBeInTheDocument();
  });

  it('keeps the choice of month when a month cannot be computed', async () => {
    const panel = await panelWith(async (month) => (month === '2026-10' ? DEMO_KPIS : null));

    choose(panel, '2026-08');

    expect(
      await within(panel).findByText('The indicators are not available yet'),
    ).toBeInTheDocument();
    expect(choice(panel)).toHaveValue('2026-08');
  });

  it('takes the current month from Vila Ria, not from UTC', async () => {
    // 00:30 on 1 October in Vila Ria, still 30 September in UTC.
    vi.setSystemTime(new Date('2026-09-30T23:30:00Z'));

    const panel = await panelWith(perMonth());

    expect(choice(panel)).toHaveValue('2026-09');
    expect(options(panel)[0]).toBe('October 2026 (so far)');
  });

  it('names the choice and the months in Portuguese', async () => {
    await i18n.changeLanguage('pt');

    const panel = await panelWith(perMonth(), 'Indicadores do serviço');

    expect(choice(panel, 'Mês')).toHaveValue('2026-10');
    expect(options(panel)[0]).toBe('novembro de 2026 (até agora)');
  });
});
