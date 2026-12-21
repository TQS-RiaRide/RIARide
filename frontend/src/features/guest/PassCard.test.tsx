import { fireEvent, render, screen } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { Pass } from '../../backend/types';
import i18n from '../../i18n';
import { requirement } from '../../test/xray';
import PassCard from './PassCard';

const pass: Pass = {
  id: 'pass-1',
  passType: 'THREE_DAY',
  status: 'INACTIVE',
  priceCents: 2500,
  depositCents: 5000,
  currency: 'EUR',
};

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

describe('PassCard', () => {
  it('marks the card busy while the pass loads', () => {
    render(<PassCard pass={undefined} loading onBuy={vi.fn()} fromPrice="€10.00" />);

    expect(screen.getByRole('region', { name: 'Your pass' })).toHaveAttribute('aria-busy', 'true');
  });

  it('offers to buy a pass when the guest has none', () => {
    const onBuy = vi.fn();
    render(<PassCard pass={null} loading={false} onBuy={onBuy} fromPrice="€10.00" />);

    fireEvent.click(screen.getByRole('button', { name: 'Buy a pass from €10.00' }));

    expect(screen.getByRole('heading', { name: 'No pass yet' })).toBeInTheDocument();
    expect(screen.getByText('It starts on your first ride.')).toBeInTheDocument();
    expect(onBuy).toHaveBeenCalledOnce();
  });

  it('offers a pass without a price while the prices are unknown', () => {
    render(<PassCard pass={null} loading={false} onBuy={vi.fn()} fromPrice={undefined} />);

    expect(screen.getByRole('button', { name: 'Buy a pass' })).toBeInTheDocument();
  });

  it('offers a new pass when the last one has ended', () => {
    render(
      <PassCard
        pass={{ ...pass, status: 'CLOSED' }}
        loading={false}
        onBuy={vi.fn()}
        fromPrice="€10.00"
      />,
    );

    expect(screen.getByRole('heading', { name: 'Pass ended' })).toBeInTheDocument();
    expect(
      screen.getByText('Your pass has ended. Buy a new one to ride again.'),
    ).toBeInTheDocument();
    expect(screen.queryByText('It starts on your first ride.')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Buy a pass from €10.00' })).toBeInTheDocument();
  });

  // BR4: a pass bought but not used yet starts on the first trip.
  it('shows a bought pass as not started, with its rule and the deposit held', () => {
    render(<PassCard pass={pass} loading={false} onBuy={vi.fn()} fromPrice="€10.00" />);

    expect(screen.getByText('3-day pass')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Not started' })).toBeInTheDocument();
    expect(
      screen.getByText('It starts on your first trip. 72 hours from your first trip.'),
    ).toBeInTheDocument();
    expect(screen.getByText('€50.00')).toBeInTheDocument();
  });

  it('shows an active pass', () => {
    render(
      <PassCard
        pass={{ ...pass, status: 'ACTIVE' }}
        loading={false}
        onBuy={vi.fn()}
        fromPrice="€10.00"
      />,
    );

    expect(screen.getByRole('heading', { name: 'Active' })).toBeInTheDocument();
    expect(screen.getByText('72 hours from your first trip.')).toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  // RIA-117: until when the pass is valid. The demo stay checks out on 28 November, so it ends at
  // 00:00 on 29 November in Vila Ria, shown as the end of 28 November (BR9).
  describe('until when the pass is valid', () => {
    requirement('RIA-117');

    it('shows an active stay pass as valid until the end of the check-out day (BR2, BR9)', () => {
      render(
        <PassCard
          pass={{
            ...pass,
            passType: 'STAY',
            status: 'ACTIVE',
            activatedAt: '2026-11-25T10:00:00Z',
            expiresAt: '2026-11-29T00:00:00Z',
            stayEndsAt: '2026-11-29T00:00:00Z',
          }}
          loading={false}
          onBuy={vi.fn()}
          fromPrice="€10.00"
        />,
      );

      expect(screen.getByText('Valid until')).toBeInTheDocument();
      expect(screen.getByText('Nov 28, 2026, end of day')).toHaveAttribute(
        'datetime',
        '2026-11-29T00:00:00Z',
      );
    });

    it('shows the end of the check-out day in Portuguese', async () => {
      await i18n.changeLanguage('pt');
      render(
        <PassCard
          pass={{ ...pass, passType: 'STAY', stayEndsAt: '2026-11-29T00:00:00Z' }}
          loading={false}
          onBuy={vi.fn()}
          fromPrice="10,00 €"
        />,
      );

      expect(screen.getByText('Válido até')).toBeInTheDocument();
      expect(screen.getByText('28/11/2026, fim do dia')).toBeInTheDocument();
    });

    it('shows the end of a summer check-out day, at 23:00 UTC', () => {
      render(
        <PassCard
          pass={{ ...pass, passType: 'STAY', stayEndsAt: '2026-07-10T23:00:00Z' }}
          loading={false}
          onBuy={vi.fn()}
          fromPrice="€10.00"
        />,
      );

      expect(screen.getByText('Jul 10, 2026, end of day')).toBeInTheDocument();
    });

    it('shows an unused stay pass as valid until the end of the stay', () => {
      render(
        <PassCard
          pass={{ ...pass, passType: 'STAY', stayEndsAt: '2026-11-29T00:00:00Z' }}
          loading={false}
          onBuy={vi.fn()}
          fromPrice="€10.00"
        />,
      );

      expect(screen.getByText('Valid until')).toBeInTheDocument();
      expect(screen.getByText('Nov 28, 2026, end of day')).toBeInTheDocument();
    });

    // BR4: an unused 3-day pass has not started its 72 hours, but cannot outlast the stay.
    it('shows an unused 3-day pass as valid at the latest until the end of the stay', () => {
      render(
        <PassCard
          pass={{ ...pass, stayEndsAt: '2026-11-29T00:00:00Z' }}
          loading={false}
          onBuy={vi.fn()}
          fromPrice="€10.00"
        />,
      );

      expect(screen.getByText('Valid at the latest until')).toBeInTheDocument();
      expect(screen.getByText('Nov 28, 2026, end of day')).toBeInTheDocument();
    });

    // BR2: a 1-day pass ends 24 hours after its first trip, at a time of day.
    it('shows the date and time when an active pass ends during the day, in Portuguese', async () => {
      await i18n.changeLanguage('pt');
      render(
        <PassCard
          pass={{
            ...pass,
            passType: 'ONE_DAY',
            status: 'ACTIVE',
            expiresAt: '2026-11-28T10:00:00Z',
          }}
          loading={false}
          onBuy={vi.fn()}
          fromPrice="10,00 €"
        />,
      );

      expect(screen.getByText('Válido até')).toBeInTheDocument();
      expect(screen.getByText(/28\/11\/2026.*10:00/u)).toBeInTheDocument();
    });

    it('shows the date and time when an active pass ends during the day, in English', () => {
      render(
        <PassCard
          pass={{
            ...pass,
            passType: 'ONE_DAY',
            status: 'ACTIVE',
            expiresAt: '2026-11-28T10:00:00Z',
          }}
          loading={false}
          onBuy={vi.fn()}
          fromPrice="€10.00"
        />,
      );

      expect(screen.getByText('Nov 28, 2026, 10:00 AM')).toBeInTheDocument();
    });

    it('shows no end while the dates are unknown', () => {
      render(<PassCard pass={pass} loading={false} onBuy={vi.fn()} fromPrice="€10.00" />);

      expect(screen.queryByText(/^Valid/u)).not.toBeInTheDocument();
    });

    // An active pass always has an expiry; the end of the stay would overstate a 1-day pass.
    it('shows no end for an active pass without an expiry', () => {
      render(
        <PassCard
          pass={{
            ...pass,
            passType: 'ONE_DAY',
            status: 'ACTIVE',
            stayEndsAt: '2026-11-29T00:00:00Z',
          }}
          loading={false}
          onBuy={vi.fn()}
          fromPrice="€10.00"
        />,
      );

      expect(screen.queryByText(/^Valid/u)).not.toBeInTheDocument();
    });
  });

  it('shows a pass whose payment is still being confirmed', () => {
    render(
      <PassCard
        pass={{ ...pass, status: 'PENDING' }}
        loading={false}
        onBuy={vi.fn()}
        fromPrice="€10.00"
      />,
    );

    expect(screen.getByRole('heading', { name: 'Almost ready' })).toBeInTheDocument();
    expect(screen.getByText('Confirming payment…')).toBeInTheDocument();
  });
});
