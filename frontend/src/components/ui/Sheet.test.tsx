import { act, render, screen } from '@testing-library/react';
import { useState } from 'react';
import { beforeEach, describe, expect, it } from 'vitest';
import i18n from '../../i18n';
import { requirement } from '../../test/xray';
import Sheet from './Sheet';

requirement('RIA-86');

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

function Opener() {
  const [open, setOpen] = useState(false);
  return (
    <>
      <button type="button" onClick={() => setOpen(true)}>
        Open
      </button>
      <Sheet open={open} onOpenChange={setOpen} title="Choose your pass">
        <button type="button">Pick me</button>
      </Sheet>
    </>
  );
}

describe('Sheet', () => {
  // Found in the I3 keyboard-only session (RIA-142): focus stayed behind the sheet, so keyboard
  // and screen reader users had to tab through the whole page to reach it (WCAG 2.4.3).
  it('moves focus into the sheet when it opens', async () => {
    render(<Opener />);
    const opener = screen.getByRole('button', { name: 'Open' });
    opener.focus();

    await act(async () => {
      opener.click();
    });

    const sheet = await screen.findByRole('dialog', { name: 'Choose your pass' });
    expect(sheet).toContainElement(document.activeElement as HTMLElement);
  });
});
