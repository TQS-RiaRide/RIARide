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
  onNoteChange: (note: string) => void;
  onCancel: () => void;
  onConfirm: () => void;
}

/** Asks the technician to confirm a close, with an optional note on the repair (RIA-1145). */
export default function CloseTicketDialog({
  open,
  vehicleCode,
  note,
  onNoteChange,
  onCancel,
  onConfirm,
}: CloseTicketDialogProps) {
  const { t } = useTranslation('maintenance');
  const noteId = useId();
  return (
    <Sheet
      open={open}
      onOpenChange={(next) => {
        if (!next) onCancel();
      }}
      title={t('close.dialog.title', { code: vehicleCode })}
      description={t('close.dialog.description')}
      footer={
        <div className="close-dialog-actions">
          <Button variant="secondary" onClick={onCancel}>
            {t('close.dialog.cancel')}
          </Button>
          <Button variant="primary" onClick={onConfirm}>
            {t('close.dialog.confirm')}
          </Button>
        </div>
      }
    >
      <div className="field">
        <label className="field-label" htmlFor={noteId}>
          {t('close.dialog.note')}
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
    </Sheet>
  );
}
