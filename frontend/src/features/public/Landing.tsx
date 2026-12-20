import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { PATHS } from '../../app/paths';
import { usePassPrices } from '../../backend/queries';
import { Icon } from '../../components/ui/ui';
import LanguageSwitcher from '../../components/LanguageSwitcher';
import { formatMoney } from '../../lib/format';
import { useAuth } from '../auth/useAuth';
import { cheapestPrice } from '../guest/prices';
import Wordmark from '../shell/Wordmark';
import RiaMap from './RiaMap';
import './public.css';

export default function Landing() {
  const { t, i18n } = useTranslation('landing');
  const { t: tAuth } = useTranslation('auth');
  const { t: tShell } = useTranslation('shell');
  const { state, login, logout } = useAuth();
  // The Keycloak session exists but the account did not load: logging in again would only come
  // back to the same error, so the way out is to end the session.
  const stuck = state.status === 'error' && state.authenticated;
  // RIA-121: the price the hotel group set; the line waits for it rather than guess.
  const prices = usePassPrices();
  const cheapest = cheapestPrice(prices.data ?? []);

  return (
    <div className="landing">
      <a className="skip-link" href="#main">
        {tShell('skip')}
      </a>
      <header className="landing-top">
        <Wordmark />
        <div className="landing-top-actions">
          <LanguageSwitcher compact />
          <button
            type="button"
            className="btn btn-ghost btn-md sq"
            onClick={stuck ? logout : () => login()}
          >
            {tAuth(stuck ? 'logOut' : 'logIn')}
          </button>
        </div>
      </header>

      <main id="main" className="landing-main">
        <section className="landing-hero" aria-labelledby="landing-title">
          <div className="landing-copy">
            <h1 id="landing-title" className="landing-title display">
              {t('title')}
            </h1>
            <p className="landing-lead">{t('lead')}</p>
            {state.status === 'error' && (
              <p role="alert" className="form-error">
                {tAuth('error')}
              </p>
            )}
            <div className="landing-ctas">
              <Link to={PATHS.signUp} className="btn btn-primary btn-lg sq">
                {t('signUp')}
              </Link>
              <button type="button" className="btn btn-secondary btn-lg sq" onClick={() => login()}>
                {t('haveAccount')}
              </button>
            </div>
            <p className="landing-fine">{t('fine')}</p>
          </div>
          <div className="landing-art" aria-hidden="true">
            <RiaMap />
          </div>
        </section>

        <ul className="landing-facts" aria-label={t('factsLabel')}>
          <li>
            <Icon name="bed" />
            <span>
              <strong>{t('facts.code.title')}</strong>
            </span>
          </li>
          <li>
            <Icon name="card" />
            <span>
              <strong>
                {cheapest
                  ? t('facts.pass.title', {
                      price: formatMoney(cheapest.priceCents, cheapest.currency, i18n.language),
                    })
                  : t('facts.pass.titleWithoutPrice')}
              </strong>
              {t('facts.pass.body')}
            </span>
          </li>
          <li>
            <Icon name="hub" />
            <span>
              <strong>{t('facts.hubs.title')}</strong>
              {t('facts.hubs.body')}
            </span>
          </li>
        </ul>
      </main>

      <footer className="landing-foot">
        <span>{t('staff')}</span>
        <button type="button" className="landing-staff-link" onClick={() => login()}>
          {t('staffLink')}
        </button>
      </footer>
    </div>
  );
}
