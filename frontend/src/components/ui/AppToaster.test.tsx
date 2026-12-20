import { act, render, screen } from '@testing-library/react';
import { I18nextProvider } from 'react-i18next';
import { toast } from 'sonner';
import { describe, expect, it } from 'vitest';
import i18n from '../../i18n';
import AppToaster from './AppToaster';

function renderToaster() {
  return render(
    <I18nextProvider i18n={i18n}>
      <AppToaster />
    </I18nextProvider>,
  );
}

describe('AppToaster', () => {
  it('takes a toast with no action out of the Tab order', async () => {
    await i18n.changeLanguage('en');
    renderToaster();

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
    await i18n.changeLanguage('en');
    renderToaster();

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

  it('labels the notifications region in Portuguese', async () => {
    await i18n.changeLanguage('pt');
    renderToaster();

    expect(screen.getByRole('region', { name: /Notificações/i })).toBeInTheDocument();
  });
});
