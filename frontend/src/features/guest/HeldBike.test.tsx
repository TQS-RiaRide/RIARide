import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { Reservation } from '../../backend/types';
import i18n from '../../i18n';
import HeldBike from './HeldBike';

const booking: Reservation = {
  id: 'r1',
  status: 'ACTIVE',
  vehicleCode: 'EB-701',
  hubId: 'h1',
  createdAt: '2026-11-30T10:00:00Z',
  expiresAt: '2026-11-30T10:15:00Z',
};

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

describe('HeldBike', () => {
  it('names the bike and how long it is held (BR11)', () => {
    render(<HeldBike booking={booking} starting={false} onStart={vi.fn()} />);

    expect(screen.getByRole('heading', { name: 'Your booking' })).toBeInTheDocument();
    expect(screen.getByText(/EB-701 is held for you for 15 min/)).toBeInTheDocument();
  });

  it('starts the trip on the held bike', async () => {
    const onStart = vi.fn();
    render(<HeldBike booking={booking} starting={false} onStart={onStart} />);

    await userEvent.click(screen.getByRole('button', { name: 'Unlock EB-701' }));

    expect(onStart).toHaveBeenCalledExactlyOnceWith('EB-701');
  });

  it('does not unlock twice while the trip is starting', async () => {
    const onStart = vi.fn();
    render(<HeldBike booking={booking} starting onStart={onStart} />);

    const unlock = screen.getByRole('button', { name: 'Unlock EB-701' });
    await userEvent.click(unlock);

    expect(unlock).toBeDisabled();
    expect(onStart).not.toHaveBeenCalled();
  });
});
