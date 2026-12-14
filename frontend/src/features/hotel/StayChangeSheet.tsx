import { useEffect } from 'react';
import { useTranslation } from 'react-i18next';
import { ProblemError } from '../../backend/problem';
import { useChangeStay } from '../../backend/queries';
import type { Stay } from '../../backend/types';
import Sheet from '../../components/ui/Sheet';
import { Button } from '../../components/ui/ui';
import type { StayChange } from './stayChange';

interface StayChangeSheetProps {
  /** The change being confirmed; it stays set while the sheet closes. */
  asked: { stay: Stay; change: StayChange } | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onDone: () => void;
}

// Always mounted, and opened by state: a sheet mounted already open closes itself again.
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
  asked,
  open,
  onOpenChange,
  onDone,
}: StayChangeSheetProps) {
  const { t } = useTranslation('hotel');
  const mutation = useChangeStay();
  const { reset } = mutation;
  // A refusal shown for one stay must not appear for the next.
  useEffect(() => {
    if (open) reset();
  }, [open, reset]);

  // Before anything is asked the sheet is closed, so these values are never shown.
  const change = asked?.change ?? 'cancel';
  const stayId = asked?.stay.id ?? '';
  const name = asked?.stay.guestName ?? '';

  return (
    <Sheet
      open={open}
      onOpenChange={onOpenChange}
      title={t(`stays.${change}.title`, { name })}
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
            onClick={() => mutation.mutate({ stayId, kind: change }, { onSuccess: onDone })}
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
