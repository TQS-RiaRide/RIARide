import { screen, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { DEMO_KPIS } from '../../backend/demoData';
import type { Kpis } from '../../backend/types';
import i18n from '../../i18n';
import { renderApp } from '../../testing/renderApp';

// Last month's four service indicators per hotel (RIA-122), with the Product Owner's definitions
// (RIA-127), and the technical metrics (RIA-123).

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

afterEach(() => {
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
  await renderApp({ path: '/hotel', user: 'manager', backend });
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
        'Availability against the SLA: share of the tickets closed last month within their 24-hour deadline (100 % if none was closed).',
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
            availabilityPct: 0,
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
