import { useEffect, useId, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { nearbyHubsOf } from '../../backend/problem';
import { useEndTrip, useHubs } from '../../backend/queries';
import LoadError from '../../components/ui/LoadError';
import Sheet from '../../components/ui/Sheet';
import { Button, Icon, Skeleton } from '../../components/ui/ui';
import { useErrorText } from '../../lib/errors';
import { formatDistance } from '../../lib/format';
import { onRadioKeyDown } from '../../lib/radioGroup';

interface EndTripSheetProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  tripId: string;
  onEnded: (hubName: string) => void;
}

// A trip ends only at a hub with a free slot (BR10). Full hubs stay in the list, disabled, so the
// guest sees why; hubs with room come first. A hub that filled up meanwhile is refused with the
// nearest hubs that have room (RIA-55), offered as one-tap choices.
export default function EndTripSheet({ open, onOpenChange, tripId, onEnded }: EndTripSheetProps) {
  const { t, i18n } = useTranslation('guest');
  const hubs = useHubs();
  const end = useEndTrip();
  const errorText = useErrorText();
  const [hubId, setHubId] = useState<string | null>(null);
  const nearestId = useId();

  const ordered = [...(hubs.data ?? [])].sort(
    (a, b) => Number(b.freeSlots > 0) - Number(a.freeSlots > 0) || a.name.localeCompare(b.name),
  );
  const chosen = ordered.find((h) => h.id === hubId && h.freeSlots > 0);
  // The hub chosen filled up before the guest confirmed: the list says so (BR10, WCAG 4.1.3).
  const filledSinceChosen = hubId !== null && !chosen && ordered.some((h) => h.id === hubId);
  const listRef = useRef<HTMLDivElement>(null);
  const nearby = end.isError ? nearbyHubsOf(end.error) : [];

  const choose = (id: string) => {
    setHubId(id);
    end.reset();
    void hubs.refetch();
  };

  useEffect(() => {
    if (open) end.reset();
    // reset only when the sheet opens
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open]);

  // After a refusal the focus moves to the hubs, so the next choice is a keystroke away (WCAG 2.4.3).
  useEffect(() => {
    if (!filledSinceChosen && !end.isError) return;
    const target =
      listRef.current?.querySelector<HTMLElement>(
        '[role="radio"][aria-checked="true"]:not(:disabled)',
      ) ?? listRef.current?.querySelector<HTMLElement>('[role="radio"]:not(:disabled)');
    target?.focus();
  }, [filledSinceChosen, end.isError]);

  const submit = () => {
    if (!chosen) return;
    end.mutate(
      { tripId, hubId: chosen.id },
      {
        onSuccess: () => {
          onOpenChange(false);
          onEnded(chosen.name);
        },
      },
    );
  };

  return (
    <Sheet
      open={open}
      onOpenChange={onOpenChange}
      title={t('end.title')}
      description={t('end.description')}
      footer={
        <Button
          variant="primary"
          size="lg"
          className="sheet-cta"
          onClick={submit}
          disabled={!chosen || end.isPending}
          busy={end.isPending}
        >
          {chosen ? t('end.submitAt', { hub: chosen.name }) : t('end.pick')}
        </Button>
      }
    >
      {hubs.isError && (
        <LoadError message={t('home.hubsError')} onRetry={() => void hubs.refetch()} />
      )}
      <div ref={listRef} role="radiogroup" aria-label={t('end.pick')} className="choice-list">
        {hubs.isPending &&
          [0, 1, 2].map((i) => (
            <div key={i} className="choice" aria-hidden="true">
              <span className="choice-main">
                <Skeleton width={140} height={14} />
              </span>
            </div>
          ))}
        {ordered.map((hub, index) => {
          const full = hub.freeSlots === 0;
          const selected = hub.id === chosen?.id;
          // One Tab stop for the group: the chosen hub, or the first with room.
          const firstFree = ordered.findIndex((h) => h.freeSlots > 0);
          const isTabStop = chosen ? selected : index === firstFree;
          return (
            <button
              key={hub.id}
              type="button"
              role="radio"
              aria-checked={selected}
              disabled={full}
              tabIndex={isTabStop ? 0 : -1}
              className="choice sq"
              onClick={() => choose(hub.id)}
              onKeyDown={(event) =>
                onRadioKeyDown(
                  event,
                  index,
                  ordered.map((h) => h.freeSlots > 0),
                  (target) => choose(ordered[target].id),
                )
              }
            >
              <span className="choice-main">
                <span className="choice-title">{hub.name}</span>
                <span className={`choice-sub ${full ? 'choice-sub-warn' : ''}`}>
                  {full ? t('end.full') : t('end.free', { count: hub.freeSlots })}
                </span>
              </span>
              {selected && (
                <span className="choice-check">
                  <Icon name="check" size={20} />
                </span>
              )}
            </button>
          );
        })}
        {hubs.isSuccess && ordered.length === 0 && <p className="field-hint">{t('end.noHubs')}</p>}
      </div>
      {filledSinceChosen && !end.isError && (
        <p role="alert" className="form-error end-error">
          {t('end.errors.full')}
        </p>
      )}
      {end.isError && (
        <p role="alert" className="form-error end-error">
          {errorText(end.error, {
            '409:Hub full': 'guest:end.errors.full',
            '409': 'guest:end.errors.notRunning',
            '404': 'guest:end.errors.unknownHub',
          })}
        </p>
      )}
      {nearby.length > 0 && (
        <div role="group" aria-labelledby={nearestId} className="end-nearest">
          <p id={nearestId} className="field-label">
            {t('end.nearest')}
          </p>
          <div className="choice-list">
            {nearby.map((hub) => (
              <button
                key={hub.hubId}
                type="button"
                className="choice sq"
                onClick={() => choose(hub.hubId)}
              >
                <span className="choice-main">
                  <span className="choice-title">{hub.name}</span>
                  <span className="choice-sub num">
                    {t('end.nearbyHub', {
                      distance: formatDistance(hub.distanceMeters, i18n.language),
                      free: t('end.free', { count: hub.freeSlots }),
                    })}
                  </span>
                </span>
              </button>
            ))}
          </div>
        </div>
      )}
    </Sheet>
  );
}
