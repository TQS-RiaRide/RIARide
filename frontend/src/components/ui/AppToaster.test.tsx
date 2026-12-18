import { act, render, screen } from '@testing-library/react';
import { toast } from 'sonner';
import { describe, expect, it } from 'vitest';
import AppToaster from './AppToaster';

describe('AppToaster', () => {
  it('takes a toast with no action out of the Tab order', async () => {
    render(<AppToaster />);

    act(() => {
      toast('Bike EB-101 is held for you.');
    });

    const message = await screen.findByText('Bike EB-101 is held for you.');
    const item = message.closest<HTMLElement>('[data-sonner-toast]');
    expect(item).not.toBeNull();
    await act(async () => {
      await Promise.resolve();
    });
    expect(item?.tabIndex).toBe(-1);
  });

  it('keeps a toast with an action reachable by keyboard', async () => {
    render(<AppToaster />);

    act(() => {
      toast('Your pass is not active.', { action: { label: 'Buy a pass', onClick: () => {} } });
    });

    const button = await screen.findByRole('button', { name: 'Buy a pass' });
    const item = button.closest<HTMLElement>('[data-sonner-toast]');
    await act(async () => {
      await Promise.resolve();
    });
    expect(item?.tabIndex).toBe(0);
  });
});
