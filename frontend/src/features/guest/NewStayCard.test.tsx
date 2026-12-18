import { fireEvent, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { ProblemError } from '../../backend/problem';
import type { GuestStay } from '../../backend/types';
import i18n from '../../i18n';
import { formatDay } from '../../lib/format';
import { requirement } from '../../test/xray';
import { renderApp } from '../../testing/renderApp';

requirement('RIA-1142');

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

afterEach(() => {
  vi.unstubAllGlobals();
  window.localStorage.clear();
});

const ENDED: GuestStay = { checkIn: '2026-11-10', checkOut: '2026-11-14', ended: true };
const NEXT: GuestStay = { checkIn: '2026-11-29', checkOut: '2026-12-03', ended: false };

function returningGuest(addStay: Backend['addStay'] = () => Promise.resolve(NEXT)) {
  const demo = createDemoBackend({ latencyMs: 0 });
  let stay = ENDED;
  const backend: Backend = {
    ...demo,
    currentStay: () => Promise.resolve(stay),
    addStay: vi.fn(async (code: string) => {
      stay = await addStay(code);
      return stay;
    }),
  };
  return backend;
}

async function submit(code: string) {
  fireEvent.change(await screen.findByLabelText('New stay code'), { target: { value: code } });
  fireEvent.click(screen.getByRole('button', { name: 'Add stay' }));
}

describe('a returning guest on the home page', () => {
  it('asks for the new stay code instead of offering a pass', async () => {
    await renderApp({ path: '/guest', user: 'guest', backend: returningGuest() });

    expect(
      await screen.findByRole('heading', { level: 2, name: 'Your stay has ended' }),
    ).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Buy a pass/ })).not.toBeInTheDocument();
  });

  it('shows no new stay form while the stay has not ended', async () => {
    await renderApp({ path: '/guest', user: 'guest' });

    expect(await screen.findByRole('button', { name: /Buy a pass from/ })).toBeInTheDocument();
    expect(screen.queryByLabelText('New stay code')).not.toBeInTheDocument();
  });

  it('adds the stay, typed with spaces and lower case, and then offers a pass', async () => {
    const backend = returningGuest();
    await renderApp({ path: '/guest', user: 'guest', backend });

    await submit(' k7m3-q9tx ');

    expect(await screen.findByRole('button', { name: /Buy a pass from/ })).toBeInTheDocument();
    expect(screen.queryByLabelText('New stay code')).not.toBeInTheDocument();
    expect(backend.addStay).toHaveBeenCalledWith('K7M3Q9TX');
  });

  it('sends nothing and says why when the code is empty', async () => {
    const backend = returningGuest();
    await renderApp({ path: '/guest', user: 'guest', backend });

    await submit('  ');

    expect(screen.getByRole('alert')).toHaveTextContent('Enter the stay code from the front desk.');
    expect(screen.getByLabelText('New stay code')).toHaveAttribute('aria-invalid', 'true');
    expect(backend.addStay).not.toHaveBeenCalled();
  });

  it.each([
    [422, 'Invalid stay code', 'This stay code is not valid. Check it with the front desk.'],
    [422, 'Stay already ended', 'That stay has already ended. Ask the front desk.'],
    [409, 'Current stay not ended', 'Your current stay has not ended yet.'],
    [409, 'Conflict', 'This stay code is not valid. Check it with the front desk.'],
  ])('explains a %i %s refusal and keeps the form', async (status, title, message) => {
    const backend = returningGuest(() => Promise.reject(new ProblemError(status, title, null, [])));
    await renderApp({ path: '/guest', user: 'guest', backend });

    await submit('ZZZZ2222');

    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent(message));
    expect(screen.getByLabelText('New stay code')).toHaveValue('ZZZZ2222');
  });

  it('names the check-in day of a stay that has not started, in Portuguese', async () => {
    await i18n.changeLanguage('pt');
    const backend = returningGuest(() =>
      Promise.reject(
        new ProblemError(422, 'Stay not started', null, [], { checkIn: '2026-12-30' }),
      ),
    );
    await renderApp({ path: '/guest', user: 'guest', backend });

    fireEvent.change(await screen.findByLabelText('Código da nova estadia'), {
      target: { value: 'ZZZZ2222' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Adicionar estadia' }));

    await waitFor(() =>
      expect(screen.getByRole('alert')).toHaveTextContent(formatDay('2026-12-30', 'pt')),
    );
  });

  it('says a bike cannot be unlocked before the new stay is added', async () => {
    const demo = returningGuest();
    const backend: Backend = { ...demo, startTrip: vi.fn(demo.startTrip) };
    await renderApp({ path: '/guest', user: 'guest', backend });
    await screen.findByLabelText('New stay code');

    fireEvent.click(await screen.findByRole('button', { name: 'Unlock EB-101' }));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(backend.startTrip).not.toHaveBeenCalled();
  });
});
