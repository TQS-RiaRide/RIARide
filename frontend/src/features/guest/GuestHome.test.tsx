import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { ProblemError } from '../../backend/problem';
import i18n from '../../i18n';
import { renderApp } from '../../testing/renderApp';
import { requirement } from '../../test/xray';

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

afterEach(() => {
  vi.unstubAllGlobals();
  window.localStorage.clear();
});

async function hubTab(name: RegExp) {
  return screen.findByRole('tab', { name });
}

describe('GuestHome', () => {
  it('greets the guest by first name and lists the bikes of the first hub', async () => {
    await renderApp({ path: '/guest', user: 'guest' });

    expect(
      screen.getByRole('heading', {
        level: 1,
        name: /^Good (morning|afternoon|evening), Sophie\.$/,
      }),
    ).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 2, name: 'Bikes' })).toBeInTheDocument();
    expect(await screen.findByRole('button', { name: 'Unlock EB-101' })).toBeInTheDocument();
    const firstTab = await hubTab(/Marés Centro/);
    expect(firstTab).toHaveAttribute('aria-selected', 'true');
    const countBadge = firstTab.querySelector('.hub-chip-count');
    expect(countBadge).toHaveAttribute('aria-label', expect.stringMatching(/\d+ bikes? docked/));
    expect(countBadge).toHaveAttribute('title', expect.stringMatching(/\d+ bikes? docked/));
  });

  // WAI-ARIA tabs: one Tab stop (the selected tab) and the arrow keys move along the list.
  it('moves between the hubs with the arrow keys, with only the selected tab in the Tab order', async () => {
    await renderApp({ path: '/guest', user: 'guest' });
    const first = await hubTab(/Marés Centro/);
    const tabs = screen.getAllByRole('tab');
    expect(tabs.filter((tab) => tab.tabIndex === 0)).toEqual([first]);

    first.focus();
    fireEvent.keyDown(first, { key: 'ArrowRight' });

    const second = tabs[1];
    expect(second).toHaveFocus();
    expect(await screen.findByRole('tab', { selected: true })).toBe(second);
    expect(screen.getAllByRole('tab').filter((tab) => tab.tabIndex === 0)).toEqual([second]);

    fireEvent.keyDown(second, { key: 'ArrowLeft' });
    expect(tabs[0]).toHaveFocus();
    fireEvent.keyDown(tabs[0], { key: 'ArrowLeft' });
    expect(tabs[tabs.length - 1]).toHaveFocus();
    fireEvent.keyDown(tabs[tabs.length - 1], { key: 'Home' });
    expect(tabs[0]).toHaveFocus();
    fireEvent.keyDown(tabs[0], { key: 'End' });
    expect(tabs[tabs.length - 1]).toHaveFocus();
  });

  it('keeps the first hub tab in the Tab order when ?hub= matches no hub', async () => {
    await renderApp({ path: '/guest?hub=unknown', user: 'guest' });
    const first = await hubTab(/Marés Centro/);
    const tabs = screen.getAllByRole('tab');
    expect(tabs.filter((tab) => tab.tabIndex === 0)).toEqual([first]);
  });

  it('shows the anonymous greeting when the user has no name', async () => {
    await renderApp({
      path: '/guest',
      user: {
        id: 'g',
        name: null,
        email: 'g@example.test',
        roles: ['GUEST'],
        workspaces: ['GUEST_DASHBOARD'],
        hotelId: null,
      },
    });

    expect(screen.getByRole('heading', { level: 1, name: 'Where to today?' })).toBeInTheDocument();
  });

  // BR12: a bike below 20 % battery cannot be unlocked; with the booked and repaired ones it is
  // only counted.
  it('counts the bikes of another hub that cannot be unlocked', async () => {
    await renderApp({ path: '/guest', user: 'guest' });

    fireEvent.click(await hubTab(/Marés Praia/));

    expect(await screen.findByRole('button', { name: 'Unlock EB-401' })).toBeEnabled();
    expect(screen.getByText('+3 unavailable')).toBeInTheDocument();
    for (const code of ['EB-372', 'EB-118', 'EB-409']) {
      expect(screen.queryByText(code)).not.toBeInTheDocument();
    }
  });

  it('opens the hub given in the address', async () => {
    await renderApp({ path: '/guest?hub=h-farol', user: 'guest' });

    expect(await screen.findByRole('button', { name: 'Unlock EB-701' })).toBeInTheDocument();
    expect(await hubTab(/Farol da Barra/)).toHaveAttribute('aria-selected', 'true');
  });

  it('offers a pass, from the cheapest price, as the main action of a guest without one', async () => {
    await renderApp({ path: '/guest', user: 'guest' });

    expect(
      await screen.findByRole('button', { name: 'Buy a pass from €10.00' }),
    ).toBeInTheDocument();
    expect(await screen.findByRole('button', { name: 'Unlock EB-101' })).toHaveClass(
      'btn-secondary',
    );
  });

  it('opens the pass sheet instead of failing when a guest without a pass unlocks a bike', async () => {
    const demo = createDemoBackend({ latencyMs: 0 });
    const backend: Backend = { ...demo, startTrip: vi.fn(demo.startTrip) };
    await renderApp({ path: '/guest', user: 'guest', backend });
    await screen.findByRole('button', { name: /Buy a pass from/ });

    fireEvent.click(await screen.findByRole('button', { name: 'Unlock EB-101' }));

    expect(await screen.findByRole('dialog', { name: 'Choose your pass' })).toBeInTheDocument();
    expect(backend.startTrip).not.toHaveBeenCalled();
  });

  it('draws Unlock as the main action once the guest has a pass', async () => {
    const backend = createDemoBackend({ latencyMs: 0 });
    await backend.buyPass('STAY', 'pm_card_visa', 'key-1');
    await renderApp({ path: '/guest', user: 'guest', backend });

    expect(await screen.findByRole('button', { name: 'Unlock EB-101' })).toHaveClass('btn-primary');
  });

  it('offers to buy a pass when the backend says the pass is not valid', async () => {
    const demo = createDemoBackend({ latencyMs: 0 });
    await demo.buyPass('STAY', 'pm_card_visa', 'key-1');
    const backend: Backend = {
      ...demo,
      startTrip: vi.fn().mockRejectedValue(new ProblemError(409, 'No valid pass', null, [])),
    };
    await renderApp({ path: '/guest', user: 'guest', backend });

    fireEvent.click(await screen.findByRole('button', { name: 'Unlock EB-101' }));

    expect(await screen.findByText('Buy a pass before your first trip.')).toBeInTheDocument();
    const toastAction = screen
      .getAllByRole('button', { name: 'Buy a pass' })
      .find((button) => button.closest('[data-sonner-toast]') !== null);
    expect(toastAction).toBeDefined();
    fireEvent.click(toastAction as HTMLElement);
    expect(await screen.findByRole('dialog', { name: 'Choose your pass' })).toBeInTheDocument();
  });

  // A bike another guest holds or out of service (Product Owner, RIA-142).
  it('says the bike is not available when the backend refuses it', async () => {
    const demo = createDemoBackend({ latencyMs: 0 });
    await demo.buyPass('STAY', 'pm_card_visa', 'key-1');
    const backend: Backend = {
      ...demo,
      startTrip: vi.fn().mockRejectedValue(new ProblemError(409, 'Bike not available', null, [])),
    };
    await renderApp({ path: '/guest', user: 'guest', backend });

    fireEvent.click(await screen.findByRole('button', { name: 'Unlock EB-101' }));

    expect(
      await screen.findByText('This bike is not available now. Choose another bike.'),
    ).toBeInTheDocument();
  });

  // A bike refused for its battery says so (Product Owner, RIA-1156).
  it('says the battery is too low when the backend refuses the bike for it', async () => {
    const demo = createDemoBackend({ latencyMs: 0 });
    await demo.buyPass('STAY', 'pm_card_visa', 'key-1');
    const backend: Backend = {
      ...demo,
      startTrip: vi.fn().mockRejectedValue(new ProblemError(409, 'Battery too low', null, [])),
    };
    await renderApp({ path: '/guest', user: 'guest', backend });

    fireEvent.click(await screen.findByRole('button', { name: 'Unlock EB-101' }));

    expect(
      await screen.findByText(
        "This bike's battery is too low to ride (below 20 %). Choose another bike.",
      ),
    ).toBeInTheDocument();
  });

  it('starts a trip from a bike in the list and opens the trip page', async () => {
    const backend = createDemoBackend({ latencyMs: 0 });
    await backend.buyPass('STAY', 'pm_card_visa', 'key-1');
    await renderApp({ path: '/guest', user: 'guest', backend });

    fireEvent.click(await screen.findByRole('button', { name: 'Unlock EB-101' }));

    expect(await screen.findByText('Unlocking')).toBeInTheDocument();
    expect(screen.getByText('EB-101')).toBeInTheDocument();
  });

  // The button is only disabled once React has drawn the pending request, so a double tap that
  // lands before that sends the start twice: the first is accepted and the second refused, and the
  // guest is told the bike is not available although the trip started.
  it('starts one trip when the guest taps Unlock twice before the screen updates', async () => {
    requirement('RIA-54');
    const demo = createDemoBackend({ latencyMs: 0 });
    await demo.buyPass('STAY', 'pm_card_visa', 'key-1');
    const startTrip = vi.fn((code: string) => demo.startTrip(code));
    await renderApp({ path: '/guest', user: 'guest', backend: { ...demo, startTrip } });
    const unlock = await screen.findByRole('button', { name: 'Unlock EB-101' });

    fireEvent.click(unlock);
    fireEvent.click(unlock);

    expect(await screen.findByText('Unlocking')).toBeInTheDocument();
    expect(startTrip).toHaveBeenCalledTimes(1);
  });

  it('starts one trip when the guest taps Use a bike code twice before the screen updates', async () => {
    requirement('RIA-54');
    const demo = createDemoBackend({ latencyMs: 0 });
    await demo.buyPass('STAY', 'pm_card_visa', 'key-1');
    const startTrip = vi.fn((code: string) => demo.startTrip(code));
    await renderApp({ path: '/guest', user: 'guest', backend: { ...demo, startTrip } });
    fireEvent.click(screen.getByRole('button', { name: 'Use a bike code' }));
    const sheet = await screen.findByRole('dialog', { name: 'Start with a bike code' });
    fireEvent.change(within(sheet).getByLabelText('Bike code'), { target: { value: 'EB-401' } });
    const unlock = within(sheet).getByRole('button', { name: 'Unlock' });

    fireEvent.click(unlock);
    fireEvent.click(unlock);

    expect(await screen.findByText('Unlocking')).toBeInTheDocument();
    expect(startTrip).toHaveBeenCalledTimes(1);
  });

  it('starts a trip from a bike code typed in the sheet', async () => {
    const backend = createDemoBackend({ latencyMs: 0 });
    await backend.buyPass('STAY', 'pm_card_visa', 'key-1');
    await renderApp({ path: '/guest', user: 'guest', backend });

    fireEvent.click(screen.getByRole('button', { name: 'Use a bike code' }));
    const sheet = await screen.findByRole('dialog', { name: 'Start with a bike code' });
    fireEvent.change(within(sheet).getByLabelText('Bike code'), { target: { value: ' eb-401 ' } });
    fireEvent.click(within(sheet).getByRole('button', { name: 'Unlock' }));

    expect(await screen.findByText('Unlocking')).toBeInTheDocument();
    expect(screen.getByText('EB-401')).toBeInTheDocument();
  });

  it('says that no bike has a code that does not exist', async () => {
    const backend = createDemoBackend({ latencyMs: 0 });
    await backend.buyPass('STAY', 'pm_card_visa', 'key-1');
    await renderApp({ path: '/guest', user: 'guest', backend });

    fireEvent.click(screen.getByRole('button', { name: 'Use a bike code' }));
    const sheet = await screen.findByRole('dialog', { name: 'Start with a bike code' });
    fireEvent.change(within(sheet).getByLabelText('Bike code'), { target: { value: 'XX-000' } });
    fireEvent.click(within(sheet).getByRole('button', { name: 'Unlock' }));

    expect(
      await screen.findByText('No bike has this code. Check the code on the frame.'),
    ).toBeInTheDocument();
  });

  // BR6: one bike at a time.
  it('links to the running trip and refuses a second bike', async () => {
    const demo = createDemoBackend({ latencyMs: 0 });
    await demo.buyPass('STAY', 'pm_card_visa', 'key-1');
    await demo.startTrip('EB-401');
    // BR6 is the backend's: this is the problem it answers for a second bike.
    const backend: Backend = {
      ...demo,
      startTrip: vi
        .fn()
        .mockRejectedValue(
          new ProblemError(
            409,
            'Trip already in progress',
            'Your pass already has a bike in use.',
            [],
          ),
        ),
    };
    await renderApp({ path: '/guest', user: 'guest', backend });

    expect(await screen.findByRole('link', { name: /Trip in progress on EB-401/ })).toHaveAttribute(
      'href',
      expect.stringMatching(/^\/guest\/trips\//),
    );
    fireEvent.click(await screen.findByRole('button', { name: 'Unlock EB-101' }));

    expect(
      await screen.findByText('You already have a bike. End that trip first.'),
    ).toBeInTheDocument();
  });

  it('shows the start errors of the backend in words', async () => {
    const demo = createDemoBackend({ latencyMs: 0 });
    await demo.buyPass('STAY', 'pm_card_visa', 'key-1');
    const backend: Backend = {
      ...demo,
      startTrip: vi.fn().mockRejectedValue(new ProblemError(403, 'Forbidden', null, [])),
    };
    await renderApp({ path: '/guest', user: 'guest', backend });

    fireEvent.click(await screen.findByRole('button', { name: 'Unlock EB-101' }));

    expect(
      await screen.findByText('Your stay is not active, so you cannot ride.'),
    ).toBeInTheDocument();
  });

  it('offers the bike code when there are no hubs', async () => {
    const demo = createDemoBackend({ latencyMs: 0 });
    const backend: Backend = { ...demo, hubs: () => Promise.resolve([]) };
    await renderApp({ path: '/guest', user: 'guest', backend });

    expect(await screen.findByText('No hubs to show yet')).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 2, name: 'Bikes' })).toBeInTheDocument();
    expect(screen.queryByRole('tablist')).not.toBeInTheDocument();
  });
});

// RIA-1098: a guest books a bike in advance and it is held for 15 minutes (RIA-90, BR11).
describe('GuestHome: booking a bike', () => {
  async function homeWithPass(overrides: Partial<Backend> = {}) {
    const demo = createDemoBackend({ latencyMs: 0 });
    await demo.buyPass('STAY', 'pm_card_visa', 'key-1');
    const backend: Backend = { ...demo, ...overrides };
    await renderApp({ path: '/guest', user: 'guest', backend });
    return backend;
  }

  it('offers to book each available bike next to Unlock', async () => {
    await homeWithPass();

    expect(await screen.findByRole('button', { name: 'Book EB-101' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Unlock EB-101' })).toBeInTheDocument();
  });

  it('books a bike and shows it held for 15 minutes with a way to unlock it', async () => {
    await homeWithPass();

    fireEvent.click(await screen.findByRole('button', { name: 'Book EB-101' }));

    const held = await screen.findByRole('region', { name: 'Your booking' });
    expect(held).toHaveTextContent(/EB-101[\s\S]*15 min/);
    expect(within(held).getByRole('button', { name: 'Unlock EB-101' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^Book / })).not.toBeInTheDocument();
  });

  it('books once when the guest taps Book twice before the screen updates', async () => {
    requirement('RIA-90');
    const demo = createDemoBackend({ latencyMs: 0 });
    await demo.buyPass('STAY', 'pm_card_visa', 'key-1');
    const bookBike = vi.fn((code: string) => demo.bookBike(code));
    await renderApp({ path: '/guest', user: 'guest', backend: { ...demo, bookBike } });
    const book = await screen.findByRole('button', { name: 'Book EB-101' });

    fireEvent.click(book);
    fireEvent.click(book);

    expect(await screen.findByRole('region', { name: 'Your booking' })).toBeInTheDocument();
    expect(bookBike).toHaveBeenCalledTimes(1);
  });

  it('shows a booking made on another device', async () => {
    const demo = createDemoBackend({ latencyMs: 0 });
    await demo.buyPass('STAY', 'pm_card_visa', 'key-1');
    await demo.bookBike('EB-101');
    await renderApp({ path: '/guest', user: 'guest', backend: demo });

    const held = await screen.findByRole('region', { name: 'Your booking' });
    expect(held).toHaveTextContent('EB-101');
  });

  it('starts a trip on the booked bike from the booking', async () => {
    await homeWithPass();
    fireEvent.click(await screen.findByRole('button', { name: 'Book EB-101' }));
    const held = await screen.findByRole('region', { name: 'Your booking' });

    fireEvent.click(within(held).getByRole('button', { name: 'Unlock EB-101' }));

    expect(await screen.findByText('Unlocking')).toBeInTheDocument();
  });

  it('opens the pass sheet when a guest without a pass books a bike', async () => {
    await renderApp({ path: '/guest', user: 'guest' });

    fireEvent.click(await screen.findByRole('button', { name: 'Book EB-101' }));

    expect(await screen.findByRole('dialog', { name: 'Choose your pass' })).toBeInTheDocument();
  });

  // A guest whose pass is no longer valid is refused with 409 (Product Owner answer on RIA-142).
  // WCAG 2.4.3 (RIA-4189): the focus moves to the held bike after booking, and stays on the
  // control after a refusal.
  it('moves the focus to the held bike after booking', async () => {
    await homeWithPass();
    const book = await screen.findByRole('button', { name: 'Book EB-101' });
    book.focus();

    fireEvent.click(book);

    const held = await screen.findByRole('region', { name: 'Your booking' });
    await waitFor(() =>
      expect(within(held).getByRole('button', { name: 'Unlock EB-101' })).toHaveFocus(),
    );
  });

  it('keeps the focus on the Book button when the booking is refused', async () => {
    await homeWithPass({
      bookBike: vi.fn().mockRejectedValue(new ProblemError(404, 'Vehicle not found', null, [])),
    });
    const book = await screen.findByRole('button', { name: 'Book EB-101' });
    book.focus();

    fireEvent.click(book);

    await screen.findByText('No bike has this code. Check the code on the frame.');
    await waitFor(() => expect(screen.getByRole('button', { name: 'Book EB-101' })).toHaveFocus());
  });

  // BR11 (RIA-4190): a booking that ends is announced, and the list of bikes is read again.
  it('announces a booking that expired', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    try {
      vi.setSystemTime(new Date('2026-12-21T12:00:00Z'));
      const demo = createDemoBackend({ latencyMs: 0 });
      await demo.buyPass('STAY', 'pm_card_visa', 'key-1');
      const createdAt = new Date(Date.now() - 14 * 60_000).toISOString();
      const expiresAt = new Date(Date.now() + 400).toISOString();
      const hubVehicles = vi.fn(demo.hubVehicles);
      const backend: Backend = {
        ...demo,
        hubVehicles,
        currentReservation: () =>
          Promise.resolve(
            Date.now() < Date.parse(expiresAt)
              ? {
                  id: 'r1',
                  status: 'ACTIVE',
                  vehicleCode: 'EB-101',
                  hubId: 'h-centro',
                  createdAt,
                  expiresAt,
                }
              : null,
          ),
      };
      await renderApp({ path: '/guest', user: 'guest', backend });
      await screen.findByRole('region', { name: 'Your booking' });
      const readsBefore = hubVehicles.mock.calls.length;

      await vi.advanceTimersByTimeAsync(700);

      expect(
        await screen.findByText('Your booking ended. The bike can be booked again.'),
      ).toBeInTheDocument();
      expect(screen.queryByRole('region', { name: 'Your booking' })).not.toBeInTheDocument();
      await waitFor(() => expect(hubVehicles.mock.calls.length).toBeGreaterThan(readsBefore));
    } finally {
      vi.useRealTimers();
    }
  });

  it('says to buy a pass when the platform refuses a booking for no valid pass', async () => {
    await homeWithPass({
      bookBike: vi.fn().mockRejectedValue(new ProblemError(409, 'No valid pass', null, [])),
    });

    fireEvent.click(await screen.findByRole('button', { name: 'Book EB-101' }));

    expect(await screen.findByText('Buy a pass before your first trip.')).toBeInTheDocument();
  });

  it('says why a booking was refused', async () => {
    await homeWithPass({
      bookBike: vi.fn().mockRejectedValue(new ProblemError(409, 'Bike not available', null, [])),
    });

    fireEvent.click(await screen.findByRole('button', { name: 'Book EB-101' }));

    expect(
      await screen.findByText('This bike is not available now. Choose another bike.'),
    ).toBeInTheDocument();
  });

  it('says the battery is too low when a booking is refused for it', async () => {
    await homeWithPass({
      bookBike: vi.fn().mockRejectedValue(new ProblemError(409, 'Battery too low', null, [])),
    });

    fireEvent.click(await screen.findByRole('button', { name: 'Book EB-101' }));

    expect(
      await screen.findByText(
        "This bike's battery is too low to ride (below 20 %). Choose another bike.",
      ),
    ).toBeInTheDocument();
  });

  // BR1, RIA-1141: a pass gives no bike before the check-in day.
  it.each(['Unlock EB-101', 'Book EB-101'])(
    'names the check-in day when "%s" is refused for a stay that has not started',
    async (action) => {
      const refusal = new ProblemError(422, 'Stay not started', null, [], {
        checkIn: '2026-12-30',
      });
      await homeWithPass({
        startTrip: vi.fn().mockRejectedValue(refusal),
        bookBike: vi.fn().mockRejectedValue(refusal),
      });

      fireEvent.click(await screen.findByRole('button', { name: action }));

      expect(
        await screen.findByText(
          /^Your stay starts on .*Dec 30\. You can book and ride from that day\.$/,
        ),
      ).toBeInTheDocument();
    },
  );
});

// Bug RIA-1140: after the pass closes the dashboard said "No pass yet", as if none was bought.
describe('GuestHome after a pass closed', () => {
  requirement('RIA-117');

  it('says the pass ended and still offers a new one', async () => {
    const backend: Backend = {
      ...createDemoBackend({ latencyMs: 0 }),
      currentPass: () => Promise.resolve(null),
      myPasses: () =>
        Promise.resolve([
          {
            id: 'pass-closed',
            passType: 'ONE_DAY',
            status: 'CLOSED',
            priceCents: 1000,
            depositCents: 5000,
            currency: 'EUR',
            depositStatus: 'REFUNDED',
            depositRefundedCents: 5000,
          },
        ]),
    };

    await renderApp({ path: '/guest', user: 'guest', backend });

    const card = await screen.findByRole('region', { name: 'Pass ended' });
    expect(screen.queryByRole('heading', { name: 'No pass yet' })).not.toBeInTheDocument();
    expect(within(card).getByRole('button', { name: /^Buy a pass/ })).toBeInTheDocument();
  });
});

// RIA-3823: guest filters available vehicles at a hub by vehicle type (All, E-bike, E-scooter).
describe('GuestHome vehicle type filter', () => {
  requirement('RIA-3823');

  it('filters vehicles by E-bike, E-scooter, and back to All', async () => {
    await renderApp({ path: '/guest?hub=h-farol', user: 'guest' });

    expect(await screen.findByRole('button', { name: 'Unlock EB-701' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Unlock EB-702' })).toBeInTheDocument();

    const filterBar = screen.getByRole('toolbar', { name: 'Filter by vehicle type' });

    fireEvent.click(within(filterBar).getByRole('button', { name: 'E-bike' }));
    expect(await screen.findByRole('button', { name: 'Unlock EB-701' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Unlock EB-702' })).not.toBeInTheDocument();
    expect(within(filterBar).getByRole('button', { name: 'E-bike' })).toHaveAttribute(
      'aria-pressed',
      'true',
    );

    fireEvent.click(within(filterBar).getByRole('button', { name: 'E-scooter' }));
    expect(await screen.findByRole('button', { name: 'Unlock EB-702' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Unlock EB-701' })).not.toBeInTheDocument();
    expect(within(filterBar).getByRole('button', { name: 'E-scooter' })).toHaveAttribute(
      'aria-pressed',
      'true',
    );

    fireEvent.click(within(filterBar).getByRole('button', { name: 'All' }));
    expect(await screen.findByRole('button', { name: 'Unlock EB-701' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Unlock EB-702' })).toBeInTheDocument();
  });

  it('shows the empty message when no vehicle matches the selected type', async () => {
    await renderApp({ path: '/guest?hub=h-historico', user: 'guest' });
    expect(await screen.findByRole('button', { name: 'Unlock EB-520' })).toBeInTheDocument();

    const filterBar = screen.getByRole('toolbar', { name: 'Filter by vehicle type' });
    fireEvent.click(within(filterBar).getByRole('button', { name: 'E-scooter' }));

    expect(await screen.findByText('No bikes here right now')).toBeInTheDocument();
  });
});
