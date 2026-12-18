import { useId } from 'react';
import { useTranslation } from 'react-i18next';
import Sheet from '../../components/ui/Sheet';
import { Button } from '../../components/ui/ui';
import { MAX_NOTE_LENGTH } from './CloseTicketDialog';

interface BatterySwapDialogProps {
  open: boolean;
  vehicleCode: string;
  note: string;
  onNoteChange: (note: string) => void;
  onCancel: () => void;
  onConfirm: () => void;
}

/** Asks the technician to confirm a battery swap, setting battery to 100 % and closing the ticket (RIA-3822). */
export default function BatterySwapDialog({
  open,
  vehicleCode,
  note,
  onNoteChange,
  onCancel,
  onConfirm,
}: BatterySwapDialogProps) {
  const { t } = useTranslation('maintenance');
  const noteId = useId();
  return (
    <Sheet
      open={open}
      onOpenChange={(next) => {
        if (!next) onCancel();
      }}
      title={t('batterySwap.dialog.title', { code: vehicleCode })}
      description={t('batterySwap.dialog.description')}
      footer={
        <div className="close-dialog-actions">
          <Button variant="secondary" onClick={onCancel}>
            {t('batterySwap.dialog.cancel')}
          </Button>
          <Button variant="primary" onClick={onConfirm}>
            {t('batterySwap.dialog.confirm')}
          </Button>
        </div>
      }
    >
      <div className="field">
        <label className="field-label" htmlFor={noteId}>
          {t('batterySwap.dialog.note')}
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
