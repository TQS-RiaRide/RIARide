import { expect, test } from '@playwright/test';
import { bikeStatus, call, closeTicket, subjectOf, tokenFor } from '../support/api';
import { FakeBikes } from '../support/bikes';
import { OPERATOR, TECHNICIAN } from '../support/env';
import { expectNoSeriousAccessibilityViolations, logIn, pageListing } from '../support/pages';
import { stationWithBikes } from '../support/trips';

// RIA-97: a fault reported by a bike over MQTT opens a maintenance ticket at once and takes the
// bike out of service, so the repair starts without a guest complaining. Mirrors
// RIA-97-automatic-ticket-for-telemetry-fault.feature; here the fault goes over the broker as the
// simulator sends it (contracts/mqtt/fault-event.schema.json) and the operator finds the ticket
// in the web UI. The ticket is assigned and closed at the end, so no run leaves it open. The
// "requirements" annotation links each result to the story in Xray.
const STORY = { type: 'requirements', description: 'RIA-97' };

interface Ticket {
  id: string;
  vehicleCode: string;
}

test.describe('Automatic ticket for a telemetry fault @RIA-97', { annotation: STORY }, () => {
  test('a fault from a bike opens a ticket the operator sees and takes the bike out of service', async ({
    page,
  }) => {
    const bikes = await FakeBikes.connect();
    const operator = await tokenFor(OPERATOR);
    const technician = await tokenFor(TECHNICIAN);
    try {
      const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
      const [code] = codes;

      await bikes.fault(code, 'BRAKES', 'Brake lever does not return');

      await expect.poll(() => bikeStatus(operator, hub.id, code)).toBe('MAINTENANCE');
      await logIn(page, OPERATOR);
      await page.getByRole('link', { name: 'Maintenance tickets' }).click();
      const list = page.getByRole('region', { name: 'Open tickets' });
      const row = await pageListing(list, code);
      await expect(row).toContainText(/brakes/i);
      await expect(row.getByText('Out of SLA')).toHaveCount(0);
      await expectNoSeriousAccessibilityViolations(page);

      const tickets = (await call(operator, 'GET', '/api/v1/tickets')) as
        Ticket[] | { content: Ticket[] };
      const open = Array.isArray(tickets) ? tickets : tickets.content;
      const ticket = open.find((t) => t.vehicleCode === code);
      expect(ticket, `no open ticket for ${code} in the API`).toBeDefined();
      await call(operator, 'PUT', `/api/v1/tickets/${ticket?.id}/technician`, {
        technicianId: subjectOf(technician),
      });
      await closeTicket(technician, ticket?.id ?? '');
    } finally {
      await bikes.disconnect();
    }
  });
});
