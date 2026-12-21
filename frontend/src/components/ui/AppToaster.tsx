import { useEffect } from 'react';
import { useTranslation } from 'react-i18next';
import { Toaster } from 'sonner';

const TOAST = '[data-sonner-toast]';

// Sonner makes every toast a Tab stop and, when focus leaves the toasts, puts it back on the
// element it came from. A toast sits last in the page, so a keyboard user who Tabs on from the
// "held for you" toast is sent back to the menu and never reaches the page's own controls until
// the toast closes (WCAG 2.1.2 and 2.4.3). A toast with no button of its own has nothing to
// operate, and a screen reader hears it through Sonner's live region, so it leaves the Tab order;
// a toast with an action (buy a pass, undo) stays reachable.
function takeInformationToastsOutOfTabOrder(): void {
  for (const toast of document.querySelectorAll<HTMLElement>(TOAST)) {
    if (toast.querySelector('button') === null) toast.tabIndex = -1;
  }
}

/** The app's toasts: bottom centre, six seconds, with no Tab stop for a toast that has no action. */
export default function AppToaster() {
  const { t } = useTranslation('shell');

  useEffect(() => {
    takeInformationToastsOutOfTabOrder();
    const observer = new MutationObserver(takeInformationToastsOutOfTabOrder);
    observer.observe(document.body, { childList: true, subtree: true });
    return () => {
      observer.disconnect();
    };
  }, []);

  return (
    <Toaster
      position="bottom-center"
      containerAriaLabel={t('notifications')}
      offset={{ bottom: 'calc(24px + env(safe-area-inset-bottom))' }}
      mobileOffset={{ bottom: 'calc(88px + env(safe-area-inset-bottom))' }}
      toastOptions={{ className: 'toast sq', duration: 6000 }}
    />
  );
}
