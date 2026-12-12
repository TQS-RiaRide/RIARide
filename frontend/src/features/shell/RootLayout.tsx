import { useEffect, useRef } from 'react';
import { useTranslation } from 'react-i18next';
import { Outlet, useLocation, useMatches, useNavigationType } from 'react-router';
import { useAuth } from '../auth/useAuth';
import { APP_NAME, titleKeyOf } from './pageTitle';
import Wordmark from './Wordmark';
import './shell.css';

// How long to wait for a page heading that renders after its data loads (the trip page).
const HEADING_WAIT_FRAMES = 60;

// After a route change, focus goes to the new page's heading so a screen reader announces it
// (WCAG 2.4.3); the main landmark is the fallback for a page that never shows one.
function focusPageHeading(): () => void {
  let frame = 0;
  let handle = 0;
  const attempt = () => {
    const heading = document.querySelector<HTMLElement>('main h1');
    if (heading) {
      if (!heading.hasAttribute('tabindex')) heading.setAttribute('tabindex', '-1');
      heading.focus({ preventScroll: true });
      return;
    }
    frame += 1;
    if (frame < HEADING_WAIT_FRAMES) {
      handle = window.requestAnimationFrame(attempt);
    } else {
      const main = document.querySelector<HTMLElement>('main');
      if (main && !main.hasAttribute('tabindex')) main.setAttribute('tabindex', '-1');
      main?.focus({ preventScroll: true });
    }
  };
  attempt();
  return () => window.cancelAnimationFrame(handle);
}

// Holds every page. While the session is checked it shows the wordmark, not a blank page.
export default function RootLayout() {
  const { state } = useAuth();
  const { t } = useTranslation('auth');
  const { pathname } = useLocation();
  const navigationType = useNavigationType();
  const matches = useMatches();
  const titleKey = titleKeyOf(matches);
  const pageTitle = titleKey ? t(titleKey as never) : undefined;
  const firstPath = useRef(pathname);

  useEffect(() => {
    document.title = pageTitle ? `${pageTitle} · ${APP_NAME}` : APP_NAME;
  }, [pageTitle]);

  useEffect(() => {
    window.scrollTo({ top: 0 });
    // The first page keeps the browser's own focus, and so does a redirect while it loads (the
    // start page to a workspace): only a move the user made within the app needs help.
    if (pathname === firstPath.current) return undefined;
    if (navigationType === 'REPLACE') {
      firstPath.current = pathname;
      return undefined;
    }
    firstPath.current = '';
    return focusPageHeading();
  }, [pathname, navigationType]);

  if (state.status === 'loading') {
    return (
      <div className="splash" role="status">
        <Wordmark size="lg" />
        <p className="splash-text">{t('loading')}</p>
      </div>
    );
  }
  return <Outlet />;
}
