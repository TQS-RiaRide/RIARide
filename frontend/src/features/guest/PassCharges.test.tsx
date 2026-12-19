import { render, screen } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import type { PassRecord } from '../../backend/types';
import i18n from '../../i18n';
import { requirement } from '../../test/xray';
import PassCharges from './PassCharges';

requirement('RIA-118');

function makePass(overrides: Partial<PassRecord> = {}): PassRecord {
  return {
    id: 'pass-1',
    passType: 'STAY',
    status: 'ACTIVE',
    priceCents: 4000,
    depositCents: 5000,
    currency: 'EUR',
    stayEndsAt: '2026-12-03T00:00:00Z',
    depositStatus: 'HELD',
    ...overrides,
  };
}

function renderCharges(pass: PassRecord) {
  return render(
    <ul>
      <PassCharges pass={pass} />
    </ul>,
  );
}

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

describe('PassCharges', () => {
  it('renders an active pass with its price and held deposit', () => {
    renderCharges(makePass());

    const rows = screen.getAllByRole('listitem');
    expect(rows).toHaveLength(2);
    expect(rows[0]).toHaveTextContent('Stay pass');
    expect(rows[0]).toHaveTextContent('€40.00');
    expect(rows[0]).not.toHaveTextContent('Pass ended');
    expect(rows[1]).toHaveTextContent('Deposit, refunded at the end');
    expect(rows[1]).toHaveTextContent('Held');
    expect(rows[1]).toHaveTextContent('€50.00');
  });

  it('renders a closed pass with its full refunded deposit', () => {
    renderCharges(
      makePass({
        status: 'CLOSED',
        expiresAt: '2026-11-29T23:59:00Z',
        depositStatus: 'REFUNDED',
        depositRefundedCents: 5000,
      }),
    );

    const rows = screen.getAllByRole('listitem');
    expect(rows[0]).toHaveTextContent('Pass ended');
    expect(rows[0]).toHaveTextContent('·');
    expect(rows[1]).toHaveTextContent('Deposit');
    expect(rows[1]).toHaveTextContent('Refunded €50.00');
    expect(rows[1]).toHaveTextContent('€50.00');
  });

  it('renders a partial deposit refund after unpaid overtime', () => {
    renderCharges(
      makePass({
        status: 'CLOSED',
        expiresAt: '2026-11-29T23:59:00Z',
        depositStatus: 'REFUNDED',
        depositRefundedCents: 4600,
      }),
    );

    expect(screen.getAllByRole('listitem')[1]).toHaveTextContent('Refunded €46.00');
  });

  it.each([
    ['WITHHELD', 'Withheld'],
    ['REFUND_FAILED', 'Refund failed'],
  ] as const)('renders %s deposit status', (depositStatus, label) => {
    renderCharges(
      makePass({
        status: 'CLOSED',
        expiresAt: '2026-11-29T23:59:00Z',
        depositStatus,
        depositRefundedCents: undefined,
      }),
    );

    expect(screen.getAllByRole('listitem')[1]).toHaveTextContent(label);
  });

  it('renders a closed pass without expiresAt without a stray separator', () => {
    renderCharges(
      makePass({
        status: 'CLOSED',
        expiresAt: undefined,
        depositStatus: 'REFUNDED',
        depositRefundedCents: 5000,
      }),
    );

    const row = screen.getAllByRole('listitem')[0];
    expect(row).toHaveTextContent('Pass ended');
    expect(row).not.toHaveTextContent('·');
  });

  it('renders Portuguese labels and formatted amounts', async () => {
    await i18n.changeLanguage('pt');
    renderCharges(
      makePass({
        status: 'CLOSED',
        expiresAt: '2026-11-29T23:59:00Z',
        depositStatus: 'REFUNDED',
        depositRefundedCents: 4600,
      }),
    );

    const rows = screen.getAllByRole('listitem');
    expect(rows[0]).toHaveTextContent('Passe estadia');
    expect(rows[1]).toHaveTextContent('Caução');
    expect(rows[1]).toHaveTextContent('Devolvida');
    expect(rows[1]).toHaveTextContent('46,00');
  });
});
