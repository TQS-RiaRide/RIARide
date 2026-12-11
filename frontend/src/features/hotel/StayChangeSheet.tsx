import { useTranslation } from 'react-i18next';
import { ProblemError } from '../../backend/problem';
import { useChangeStay } from '../../backend/queries';
import type { Stay } from '../../backend/types';
import Sheet from '../../components/ui/Sheet';
import { Button } from '../../components/ui/ui';
import type { StayChange } from './stayChange';

interface StayChangeSheetProps {
  stay: Stay;
  change: StayChange;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onDone: () => void;
}

// What the backend's refusal means for the manager; anything else can be tried again.
function errorKey(error: Error) {
  const title = error instanceof ProblemError ? error.title : '';
  if (title === 'Stay has a pass') return 'stays.errors.hasPass';
  if (title === 'Stay already started' || title === 'Stay not in progress') {
    return 'stays.errors.changed';
  }
  return 'stays.errors.generic';
}

/** Asks the manager to confirm an early check-out or a cancellation, which cannot be undone. */
export default function StayChangeSheet({
  stay,
  change,
  open,
  onOpenChange,
  onDone,
}: StayChangeSheetProps) {
  const { t } = useTranslation('hotel');
  const mutation = useChangeStay();

  return (
    <Sheet
      open={open}
      onOpenChange={onOpenChange}
      title={t(`stays.${change}.title`, { name: stay.guestName })}
      description={t(`stays.${change}.body`)}
      footer={
        <div className="stay-confirm">
          <Button variant="ghost" onClick={() => onOpenChange(false)}>
            {t('stays.keep')}
          </Button>
          <Button
            variant="primary"
            busy={mutation.isPending}
            disabled={mutation.isPending}
            onClick={() =>
              mutation.mutate({ stayId: stay.id, kind: change }, { onSuccess: onDone })
            }
          >
            {t(`stays.${change}.confirm`)}
          </Button>
        </div>
      }
    >
      {mutation.isError && (
        <p role="alert" className="form-error">
          {t(errorKey(mutation.error))}
        </p>
      )}
    </Sheet>
  );
}
