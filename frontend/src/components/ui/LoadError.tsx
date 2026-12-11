import { useTranslation } from 'react-i18next';
import { Button } from './ui';

interface LoadErrorProps {
  message: string;
  onRetry: () => void;
}

// A load that failed (RIA-1138): says what could not be read and offers another try. Screens show
// it in place of their empty state, and above data kept from an earlier load.
export default function LoadError({ message, onRetry }: LoadErrorProps) {
  const { t } = useTranslation('ui');
  return (
    <div role="alert" className="form-error load-error">
      <span>{message}</span>
      <Button size="sm" onClick={onRetry}>
        {t('loadError.retry')}
      </Button>
    </div>
  );
}
