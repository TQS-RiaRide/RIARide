import { useEffect, useId, useRef, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { toast } from 'sonner';
import { useHubs, useRelocateVehicle } from '../../backend/queries';
import type { FleetVehicle } from '../../backend/types';
import LoadError from '../../components/ui/LoadError';
import Sheet from '../../components/ui/Sheet';
import { Button } from '../../components/ui/ui';
import { useErrorText } from '../../lib/errors';

interface MoveBikeSheetProps {
  vehicle: FleetVehicle | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

// Moves a docked bike (available or in maintenance) to another hub with a free slot (RIA-91, #329).
export default function MoveBikeSheet({ vehicle, open, onOpenChange }: MoveBikeSheetProps) {
  const { t } = useTranslation('fleet');
  const hubs = useHubs();
  const relocate = useRelocateVehicle();
  const errorText = useErrorText();
  const [hubId, setHubId] = useState('');
  const selectRef = useRef<HTMLSelectElement>(null);
  const ids = { hub: useId(), from: useId(), error: useId() };

  const destinations =
    hubs.data?.filter((hub) => hub.freeSlots > 0 && hub.id !== vehicle?.hubId) ?? [];

  useEffect(() => {
    if (open) {
      setHubId('');
      relocate.reset();
    }
    // reset only when the sheet opens or switches to another bike
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, vehicle?.id]);

  const chosenHub = hubId || destinations[0]?.id || '';
  const destination = destinations.find((hub) => hub.id === chosenHub);

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!vehicle?.id || !chosenHub) return;
    relocate.mutate(
      { vehicleId: vehicle.id, hubId: chosenHub },
      {
        onSuccess: () => {
          toast.success(
            t('moveBike.done', {
              code: vehicle.code,
              hub: destination?.name ?? chosenHub,
            }),
          );
          onOpenChange(false);
        },
      },
    );
  };

  return (
    <Sheet
      open={open}
      onOpenChange={onOpenChange}
      title={t('moveBike.title', { code: vehicle?.code ?? '' })}
      initialFocusRef={selectRef}
    >
      <form className="sheet-form" onSubmit={submit} noValidate>
        <p id={ids.from} className="field-hint">
          {vehicle?.hubName ? t('moveBike.from', { hub: vehicle.hubName }) : t('moveBike.fromNone')}
        </p>
        <div className="field">
          <label className="field-label" htmlFor={ids.hub}>
            {t('moveBike.hub')}
          </label>
          <select
            ref={selectRef}
            id={ids.hub}
            className="input sq"
            value={chosenHub}
            onChange={(event) => setHubId(event.target.value)}
            disabled={destinations.length === 0}
            aria-describedby={relocate.isError ? `${ids.from} ${ids.error}` : ids.from}
          >
            {destinations.map((hub) => (
              <option key={hub.id} value={hub.id}>
                {t('moveBike.hubOption', { name: hub.name, count: hub.freeSlots })}
              </option>
            ))}
          </select>
          {hubs.isError && (
            <LoadError message={t('loadError.hubs')} onRetry={() => void hubs.refetch()} />
          )}
          {hubs.isSuccess && destinations.length === 0 && (
            <p className="field-hint">{t('moveBike.noRoom')}</p>
          )}
        </div>
        {relocate.isError && (
          <p id={ids.error} role="alert" className="form-error">
            {errorText(relocate.error, {
              '409:Hub full': 'fleet:moveBike.errors.full',
              '409:Bike cannot be moved': 'fleet:moveBike.errors.notMovable',
              '404': 'fleet:moveBike.errors.notFound',
            })}
          </p>
        )}
        <Button
          type="submit"
          variant="primary"
          size="lg"
          busy={relocate.isPending}
          disabled={relocate.isPending || !vehicle?.id || !chosenHub}
        >
          {t('moveBike.submit')}
        </Button>
      </form>
    </Sheet>
  );
}
