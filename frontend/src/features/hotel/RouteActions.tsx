import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useDeleteRoute } from '../../backend/queries';
import type { SuggestedRoute } from '../../backend/types';
import { Button } from '../../components/ui/ui';
import { useErrorText } from '../../lib/errors';

// Edit and delete on a published route (RIA-1149). Deleting asks first: guests lose the route.
export default function RouteActions({
  route,
  onEdit,
  onDeleted,
}: {
  route: SuggestedRoute;
  onEdit: () => void;
  onDeleted: () => void;
}) {
  const { t } = useTranslation('hotel');
  const remove = useDeleteRoute();
  const errorText = useErrorText();
  const [confirming, setConfirming] = useState(false);

  // The promise, not mutate's callback: the refetched list drops this row before a callback runs.
  const confirm = () =>
    void remove.mutateAsync(route.id).then(onDeleted, () => {
      // The mutation keeps the error, which the row shows.
    });

  if (!confirming) {
    return (
      <span className="route-actions">
        <Button size="sm" onClick={onEdit} aria-label={t('routes.editLabel', { name: route.name })}>
          {t('routes.edit')}
        </Button>
        <Button
          size="sm"
          onClick={() => setConfirming(true)}
          aria-label={t('routes.deleteLabel', { name: route.name })}
        >
          {t('routes.delete')}
        </Button>
      </span>
    );
  }
  return (
    <span className="route-actions">
      <span className="route-confirm">{t('routes.confirm', { name: route.name })}</span>
      <Button size="sm" onClick={confirm} busy={remove.isPending} disabled={remove.isPending}>
        {t('routes.confirmDelete')}
      </Button>
      <Button
        size="sm"
        onClick={() => {
          remove.reset();
          setConfirming(false);
        }}
      >
        {t('routes.keep')}
      </Button>
      {remove.isError && (
        <span role="alert" className="form-error">
          {errorText(remove.error, { '403': 'hotel:routes.errors.cannotChange' })}
        </span>
      )}
    </span>
  );
}
