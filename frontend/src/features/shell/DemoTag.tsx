import { useTranslation } from 'react-i18next';
import { useBackend } from '../../backend/BackendContext';

// Staging and production share the same immutable Docker image (ADR 0011): staging is served on
// port 8443 (infra/deploy/bootstrap-vm.sh) or a staging subdomain, while production uses 443.
export function isStagingLocation(loc: Pick<Location, 'hostname' | 'port'>): boolean {
  return loc.port === '8443' || loc.hostname.startsWith('staging.');
}

// A quiet tag next to the wordmark while running on the in-memory demo backend or in staging.
export default function DemoTag({ tone = 'default' }: { tone?: 'default' | 'on-ink' }) {
  const { t } = useTranslation('shell');
  const { mode } = useBackend();
  if (mode === 'demo') {
    return <span className={`demo-tag demo-tag-${tone}`}>{t('demo')}</span>;
  }
  if (typeof window !== 'undefined' && isStagingLocation(window.location)) {
    return <span className={`demo-tag demo-tag-staging demo-tag-${tone}`}>{t('staging')}</span>;
  }
  return null;
}
