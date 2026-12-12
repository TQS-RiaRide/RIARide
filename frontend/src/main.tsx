import '@fontsource-variable/hanken-grotesk';
import { StrictMode } from 'react';
import { createRoot, type Root } from 'react-dom/client';
import { dataMode } from './backend/config';
import i18n from './i18n';
import { KcPage, type KcContext } from './keycloak-theme/kc.gen';
import { followKeycloakLanguage } from './keycloak-theme/login/language';
import { showLoadFailure } from './showLoadFailure';
import './styles/tokens.css';
import './styles/base.css';

const container = document.getElementById('root');
if (!container) {
  throw new Error('Missing #root element in index.html');
}
const root = createRoot(container);

// The same bundle draws Keycloak's login pages, inside Keycloak, with the app's components.
if (window.kcContext) {
  void renderKeycloakPage(root, window.kcContext);
} else {
  void showLoadFailure(root, renderApp(root));
}

async function renderKeycloakPage(target: Root, kcContext: KcContext) {
  await followKeycloakLanguage(i18n, kcContext.locale?.currentLanguageTag);
  target.render(
    <StrictMode>
      <KcPage kcContext={kcContext} />
    </StrictMode>,
  );
}

async function renderApp(target: Root) {
  // The app is loaded only here, so Keycloak's login pages, drawn by the same build, do not
  // download it (Lighthouse on the login page, RIA-1117).
  const [{ default: App }, { default: AuthProvider }] = await Promise.all([
    import('./App'),
    import('./features/auth/AuthProvider'),
  ]);
  // One auth client for the whole app, created outside React so StrictMode cannot create two.
  // import.meta.env.PROD is a constant in a build, so Vite drops the demo branch and its chunks.
  if (import.meta.env.PROD || dataMode() === 'live') {
    const [{ keycloakConfig }, { createKeycloakClient }] = await Promise.all([
      import('./features/auth/config'),
      import('./features/auth/keycloakClient'),
    ]);
    target.render(
      <StrictMode>
        <AuthProvider client={createKeycloakClient(keycloakConfig)}>
          <App />
        </AuthProvider>
      </StrictMode>,
    );
    return;
  }
  // Demo mode swaps Keycloak for synthetic personas and the API for in-memory data. Both are
  // loaded only here: production builds are always live, so Vite leaves them out.
  const [{ createDemoAuthClient, loadDemoUser }, { createDemoBackend }] = await Promise.all([
    import('./features/auth/demoAuth'),
    import('./backend/demoBackend'),
  ]);
  target.render(
    <StrictMode>
      <AuthProvider client={createDemoAuthClient()} loadUser={loadDemoUser}>
        <App backend={createDemoBackend()} />
      </AuthProvider>
    </StrictMode>,
  );
}
