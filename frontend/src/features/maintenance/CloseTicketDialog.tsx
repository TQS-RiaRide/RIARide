import { useId } from 'react';
import { useTranslation } from 'react-i18next';
import Sheet from '../../components/ui/Sheet';
import { Button } from '../../components/ui/ui';

// The backend's limit on a resolution note (RIA-1145).
export const MAX_NOTE_LENGTH = 500;

interface CloseTicketDialogProps {
  open: boolean;
  vehicleCode: string;
  note: string;
  /** Translation section: 'close' for a normal repair (RIA-1145), 'batterySwap' for a swap (RIA-3822). */
  action?: 'close' | 'batterySwap';
  /** Whether the ticket is linked to a guest's pass, so damage can be attributed (RIA-114). */
  linkedToGuest?: boolean;
  damageAttributed?: boolean;
  onNoteChange: (note: string) => void;
  onDamageChange?: (damageAttributed: boolean) => void;
  onCancel: () => void;
  onConfirm: () => void;
}

/** Asks the technician to confirm closing a ticket or recording a battery swap, with an optional note. */
export default function CloseTicketDialog({
  open,
  vehicleCode,
  note,
  action = 'close',
  linkedToGuest = false,
  damageAttributed = false,
  onNoteChange,
  onDamageChange,
  onCancel,
  onConfirm,
}: CloseTicketDialogProps) {
  const { t } = useTranslation('maintenance');
  const noteId = useId();
  const damageId = useId();
  return (
    <Sheet
      open={open}
      onOpenChange={(next) => {
        if (!next) onCancel();
      }}
      title={t(`${action}.dialog.title`, { code: vehicleCode })}
      description={t(`${action}.dialog.description`)}
      footer={
        <div className="close-dialog-actions">
          <Button variant="secondary" onClick={onCancel}>
            {t(`${action}.dialog.cancel`)}
          </Button>
          <Button variant="primary" onClick={onConfirm}>
            {t(`${action}.dialog.confirm`)}
          </Button>
        </div>
      }
    >
      <div className="field">
        <label className="field-label" htmlFor={noteId}>
          {t(`${action}.dialog.note`)}
        </label>
        <textarea
          id={noteId}
          className="input sq"
          rows={4}
          maxLength={MAX_NOTE_LENGTH}
          value={note}
          onChange={(event) => onNoteChange(event.target.value)}
        />
        <p className="field-hint num counter" aria-hidden="true">
          {note.length}/{MAX_NOTE_LENGTH}
        </p>
      </div>
      {linkedToGuest && (
        <div className="field">
          <label className="field-label" htmlFor={damageId}>
            <input
              id={damageId}
              type="checkbox"
              checked={damageAttributed}
              onChange={(event) => onDamageChange?.(event.target.checked)}
            />{' '}
            {t('close.dialog.damage')}
          </label>
          <p className="field-hint">{t('close.dialog.damageHint')}</p>
        </div>
      )}
    </Sheet>
  );
}
