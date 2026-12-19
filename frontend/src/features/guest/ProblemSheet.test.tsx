import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { ProblemError } from '../../backend/problem';
import i18n from '../../i18n';
import { requirement } from '../../test/xray';
import { renderApp } from '../../testing/renderApp';

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
  window.localStorage.clear();
});

// A demo platform with a ride already confirmed by telemetry on EB-401.
async function ridingBackend(): Promise<{ backend: Backend; tripId: string }> {
  let offsetMs = 0;
  const backend = createDemoBackend({ latencyMs: 0, now: () => Date.now() + offsetMs });
  await backend.buyPass('STAY', 'pm_card_visa', 'key-1');
  const trip = await backend.startTrip('EB-401');
  offsetMs = 3000;
  return { backend, tripId: trip.id };
}

async function openProblemSheet(backend: Backend, tripId: string) {
  await renderApp({ path: `/guest/trips/${tripId}`, user: 'guest', backend });
  fireEvent.click(await screen.findByRole('button', { name: 'Report a problem' }));
  return screen.findByRole('dialog', { name: 'Report a problem' });
}

describe('ProblemSheet', () => {
  requirement('RIA-3830');
  it('keeps the send button disabled until the guest writes what is wrong', async () => {
    const { backend, tripId } = await ridingBackend();

    const sheet = await openProblemSheet(backend, tripId);

    const send = within(sheet).getByRole('button', { name: 'Send report' });
    expect(send).toBeDisabled();
    fireEvent.change(within(sheet).getByLabelText('What is wrong?'), { target: { value: '   ' } });
    expect(send).toBeDisabled();
    fireEvent.change(within(sheet).getByLabelText('What is wrong?'), {
      target: { value: 'The brake squeals' },
    });
    expect(send).toBeEnabled();
  });

  it('sends the report for this trip, closes the sheet and thanks the guest', async () => {
    const { backend, tripId } = await ridingBackend();
    const reportProblem = vi.fn(() => Promise.resolve());
    const sheet = await openProblemSheet({ ...backend, reportProblem }, tripId);

    fireEvent.change(within(sheet).getByLabelText('What is wrong?'), {
      target: { value: '  The brake squeals ' },
    });
    fireEvent.click(within(sheet).getByRole('button', { name: 'Send report' }));

    await waitFor(() => {
      expect(reportProblem).toHaveBeenCalledWith(tripId, 'The brake squeals');
    });
    expect(await screen.findByText('Thank you. The operator has your report.')).toBeInTheDocument();
  });

  it('shows the refusal of a second report and keeps the sheet open', async () => {
    const { backend, tripId } = await ridingBackend();
    const refused = new ProblemError(
      409,
      'Problem already reported',
      'You already reported a problem with this trip. The operator has it.',
      [],
    );
    const sheet = await openProblemSheet(
      { ...backend, reportProblem: () => Promise.reject(refused) },
      tripId,
    );

    fireEvent.change(within(sheet).getByLabelText('What is wrong?'), {
      target: { value: 'Still squeals' },
    });
    fireEvent.click(within(sheet).getByRole('button', { name: 'Send report' }));

    expect(await within(sheet).findByRole('alert')).toHaveTextContent(
      'You already reported a problem with this trip. The operator has it.',
    );
    expect(screen.getByRole('dialog', { name: 'Report a problem' })).toBeInTheDocument();
  });

  it('explains when the 30-minute report window has passed', async () => {
    const { backend, tripId } = await ridingBackend();
    const refused = new ProblemError(
      409,
      'Problem not reportable',
      'The report window has closed.',
      [],
    );
    const sheet = await openProblemSheet(
      { ...backend, reportProblem: () => Promise.reject(refused) },
      tripId,
    );

    fireEvent.change(within(sheet).getByLabelText('What is wrong?'), {
      target: { value: 'Flat tyre' },
    });
    fireEvent.click(within(sheet).getByRole('button', { name: 'Send report' }));

    expect(await within(sheet).findByRole('alert')).toHaveTextContent(
      'Problems can only be reported during a trip or within 30 minutes after it ends.',
    );
    expect(screen.getByRole('dialog', { name: 'Report a problem' })).toBeInTheDocument();
  });

  it('offers no report for a trip that is still unlocking', async () => {
    const demo = createDemoBackend({ latencyMs: 0 });
    await demo.buyPass('STAY', 'pm_card_visa', 'key-1');
    const trip = await demo.startTrip('EB-401');
    const backend: Backend = {
      ...demo,
      trip: () => Promise.resolve({ ...trip, status: 'STARTING' }),
    };

    await renderApp({ path: `/guest/trips/${trip.id}`, user: 'guest', backend });

    expect(await screen.findByText('Unlocking…')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Report a problem' })).not.toBeInTheDocument();
  });

  it('offers no report for a trip that failed to unlock', async () => {
    const demo = createDemoBackend({ latencyMs: 0 });
    await demo.buyPass('STAY', 'pm_card_visa', 'key-1');
    const trip = await demo.startTrip('EB-401');
    const backend: Backend = {
      ...demo,
      trip: () => Promise.resolve({ ...trip, status: 'FAILED', startedAt: null }),
    };

    await renderApp({ path: `/guest/trips/${trip.id}`, user: 'guest', backend });

    expect(await screen.findByRole('alert')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Report a problem' })).not.toBeInTheDocument();
  });

  it('keeps the report button at exactly 30 minutes after the trip ended', async () => {
    const endedAt = Date.parse('2026-12-19T10:00:00.000Z');
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(endedAt + 30 * 60 * 1000);
    const demo = createDemoBackend({ latencyMs: 0 });
    await demo.buyPass('STAY', 'pm_card_visa', 'key-1');
    const trip = await demo.startTrip('EB-401');
    const backend: Backend = {
      ...demo,
      trip: () =>
        Promise.resolve({
          ...trip,
          status: 'ENDED',
          startedAt: new Date(endedAt - 10 * 60 * 1000).toISOString(),
          endedAt: new Date(endedAt).toISOString(),
        }),
    };

    await renderApp({ path: `/guest/trips/${trip.id}`, user: 'guest', backend });

    expect(await screen.findByRole('button', { name: 'Report a problem' })).toBeInTheDocument();
  });

  it('hides the report button 1 ms after the 30-minute window ends', async () => {
    const endedAt = Date.parse('2026-12-19T10:00:00.000Z');
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(endedAt + 30 * 60 * 1000 + 1);
    const demo = createDemoBackend({ latencyMs: 0 });
    await demo.buyPass('STAY', 'pm_card_visa', 'key-1');
    const trip = await demo.startTrip('EB-401');
    const backend: Backend = {
      ...demo,
      trip: () =>
        Promise.resolve({
          ...trip,
          status: 'ENDED',
          startedAt: new Date(endedAt - 10 * 60 * 1000).toISOString(),
          endedAt: new Date(endedAt).toISOString(),
        }),
    };

    await renderApp({ path: `/guest/trips/${trip.id}`, user: 'guest', backend });

    expect(await screen.findByRole('heading', { level: 1, name: /Ended/ })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Report a problem' })).not.toBeInTheDocument();
  });

  it('hides the report button 1 second after the 30-minute window ends', async () => {
    const endedAt = Date.parse('2026-12-19T10:00:00.000Z');
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(endedAt + 30 * 60 * 1000 + 1000);
    const demo = createDemoBackend({ latencyMs: 0 });
    await demo.buyPass('STAY', 'pm_card_visa', 'key-1');
    const trip = await demo.startTrip('EB-401');
    const backend: Backend = {
      ...demo,
      trip: () =>
        Promise.resolve({
          ...trip,
          status: 'ENDED',
          startedAt: new Date(endedAt - 10 * 60 * 1000).toISOString(),
          endedAt: new Date(endedAt).toISOString(),
        }),
    };

    await renderApp({ path: `/guest/trips/${trip.id}`, user: 'guest', backend });

    expect(await screen.findByRole('heading', { level: 1, name: /Ended/ })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Report a problem' })).not.toBeInTheDocument();
  });
});
