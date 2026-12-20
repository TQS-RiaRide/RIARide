import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, fireEvent, render, screen } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { BackendProvider } from '../../backend/BackendContext';
import { createDemoBackend } from '../../backend/demoBackend';
import { ProblemError } from '../../backend/problem';
import i18n from '../../i18n';
import { requirement } from '../../test/xray';
import UsageRulesPanel from './UsageRulesPanel';

requirement('RIA-96');

function renderPanel(backend: Backend) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <BackendProvider backend={backend}>
        <UsageRulesPanel />
      </BackendProvider>
    </QueryClientProvider>,
  );
}

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

describe('UsageRulesPanel', () => {
  it('shows a loading skeleton before the usage rule resolves', () => {
    const backend: Backend = {
      ...createDemoBackend({ latencyMs: 0 }),
      usageRule: () => new Promise(() => undefined),
    };

    renderPanel(backend);

    expect(screen.getByRole('region', { name: 'Rules of use' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Save' })).not.toBeInTheDocument();
  });

  it('shows a load error and retries when clicked', async () => {
    const usageRule = vi
      .fn<Backend['usageRule']>()
      .mockRejectedValueOnce(new Error('network down'))
      .mockResolvedValueOnce({
        maxTripDurationMinutes: 180,
        effectiveFrom: '2026-11-30T10:00:00Z',
      });
    const backend: Backend = { ...createDemoBackend({ latencyMs: 0 }), usageRule };

    renderPanel(backend);

    expect(
      await screen.findByText('The rules of use could not be loaded. Try again in a moment.'),
    ).toBeInTheDocument();
    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: 'Try again' }));
    });
    expect(await screen.findByLabelText('Maximum trip duration (hours)')).toHaveValue('3');
    expect(usageRule).toHaveBeenCalledTimes(2);
  });

  it('saves a valid duration and shows confirmation', async () => {
    const changeUsageRule = vi
      .fn<Backend['changeUsageRule']>()
      .mockResolvedValue({ maxTripDurationMinutes: 150, effectiveFrom: '2026-11-30T10:00:00Z' });
    const backend: Backend = { ...createDemoBackend({ latencyMs: 0 }), changeUsageRule };

    renderPanel(backend);
    const input = await screen.findByLabelText('Maximum trip duration (hours)');
    fireEvent.change(input, { target: { value: '2.5' } });
    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: 'Save' }));
    });

    expect(changeUsageRule).toHaveBeenCalledWith(150);
    expect(await screen.findByRole('status')).toHaveTextContent(
      'Trips that start from now on can last up to 2.5 h.',
    );
  });

  it.each(['0', '-1', 'abc'])(
    'rejects invalid duration %s without calling the backend',
    async (value) => {
      const changeUsageRule = vi.fn<Backend['changeUsageRule']>();
      const backend: Backend = { ...createDemoBackend({ latencyMs: 0 }), changeUsageRule };

      renderPanel(backend);
      const input = await screen.findByLabelText('Maximum trip duration (hours)');
      fireEvent.change(input, { target: { value } });
      await act(async () => {
        fireEvent.click(screen.getByRole('button', { name: 'Save' }));
      });

      expect(input).toHaveAttribute('aria-invalid', 'true');
      expect(screen.getByRole('alert')).toHaveTextContent(
        'Enter a duration from 0.25 to 24 hours.',
      );
      expect(changeUsageRule).not.toHaveBeenCalled();
    },
  );

  it.each([
    [409, 'Someone changed the rules at the same time. Reload and try again.'],
    [403, 'Your account cannot change the rules of use.'],
    [400, 'Enter a duration from 0.25 to 24 hours.'],
  ])('maps HTTP %s errors to the translated alert message', async (status, message) => {
    const changeUsageRule = vi
      .fn<Backend['changeUsageRule']>()
      .mockRejectedValue(new ProblemError(status, 'Error', 'Rejected', []));
    const backend: Backend = { ...createDemoBackend({ latencyMs: 0 }), changeUsageRule };

    renderPanel(backend);
    const input = await screen.findByLabelText('Maximum trip duration (hours)');
    fireEvent.change(input, { target: { value: '2' } });
    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: 'Save' }));
    });

    expect(await screen.findByRole('alert')).toHaveTextContent(message);
  });
});
