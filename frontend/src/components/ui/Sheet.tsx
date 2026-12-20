import { useEffect, useLayoutEffect, useRef, type ReactNode, type RefObject } from 'react';
import { useTranslation } from 'react-i18next';
import { Drawer } from 'vaul';
import { useBackToClose, useMediaQuery } from '../../lib/hooks';
import { Icon } from './ui';
import './sheet.css';

interface SheetProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  title: string;
  description?: string;
  children: ReactNode;
  footer?: ReactNode;
  /** Element to focus when the sheet opens instead of the close button. */
  initialFocusRef?: RefObject<HTMLElement | null>;
}

/**
 * A bottom sheet on phones (drag down to dismiss, the drag can be caught and reversed midway)
 * and a side panel on wider screens. The system back gesture closes it (predictive back).
 */
export default function Sheet({
  open,
  onOpenChange,
  title,
  description,
  children,
  footer,
  initialFocusRef,
}: SheetProps) {
  const { t } = useTranslation('ui');
  const wide = useMediaQuery('(min-width: 768px)');
  useBackToClose(open, () => onOpenChange(false));
  // The sheets open from state, not from a Drawer.Trigger, so Radix has no control to give focus
  // back to and leaves it on the body. Remember what had focus when the sheet opened instead.
  const opener = useRef<HTMLElement | null>(null);
  const restore = useRef<number | undefined>(undefined);
  useLayoutEffect(() => {
    const active = document.activeElement;
    if (open && active instanceof HTMLElement && active !== document.body) {
      opener.current = active;
    }
  }, [open]);
  useEffect(() => () => window.clearTimeout(restore.current), []);

  return (
    <Drawer.Root
      key={wide ? 'side' : 'bottom'}
      open={open}
      onOpenChange={onOpenChange}
      direction={wide ? 'right' : 'bottom'}
      // vaul leaves focus behind the sheet unless asked; keyboard users must land inside it.
      autoFocus
    >
      <Drawer.Portal>
        <Drawer.Overlay className="sheet-overlay" />
        <Drawer.Content
          className={`sheet sq ${wide ? 'sheet-side' : 'sheet-bottom'}`}
          aria-describedby={undefined}
          onOpenAutoFocus={(event) => {
            const target = initialFocusRef?.current;
            if (target && !target.matches(':disabled')) {
              event.preventDefault();
              target.focus();
            }
          }}
          onCloseAutoFocus={(event) => {
            event.preventDefault();
            const target = opener.current;
            opener.current = null;
            // Focusing now would be undone while the sheet's focus guards are still in place. If
            // something else took focus meanwhile (a new page's heading), it keeps it.
            restore.current = window.setTimeout(() => {
              const active = document.activeElement;
              const free = !active || active === document.body;
              if (free && target?.isConnected) target.focus();
            }, 0);
          }}
        >
          {!wide && <div className="sheet-grabber" aria-hidden="true" />}
          <header className="sheet-head">
            <div>
              <Drawer.Title className="sheet-title display">{title}</Drawer.Title>
              {description && (
                <Drawer.Description className="sheet-description">{description}</Drawer.Description>
              )}
            </div>
            <Drawer.Close className="icon-btn hit-slop sq" aria-label={t('close')}>
              <Icon name="close" />
            </Drawer.Close>
          </header>
          <div className="sheet-body">{children}</div>
          {footer && <footer className="sheet-foot">{footer}</footer>}
        </Drawer.Content>
      </Drawer.Portal>
    </Drawer.Root>
  );
}
