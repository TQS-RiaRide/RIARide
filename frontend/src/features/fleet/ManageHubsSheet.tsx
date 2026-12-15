import { useId, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { toast } from 'sonner';
import { useHubs, useRemoveHub, useUpdateHub } from '../../backend/queries';
import type { Hub } from '../../backend/types';
import Sheet from '../../components/ui/Sheet';
import { Button } from '../../components/ui/ui';
import { refusedFields, useErrorText } from '../../lib/errors';

interface ManageHubsSheetProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

type Mode = 'view' | 'edit' | 'remove';

// Renames, moves and removes hubs (RIA-1149). A removed hub leaves the network; its trips stay.
export default function ManageHubsSheet({ open, onOpenChange }: ManageHubsSheetProps) {
  const { t } = useTranslation('fleet');
  const hubs = useHubs();

  return (
    <Sheet open={open} onOpenChange={onOpenChange} title={t('manageHubs.title')}>
      <ul className="manage-hubs">
        {hubs.data?.map((hub) => (
          <HubRow key={hub.id} hub={hub} />
        ))}
      </ul>
    </Sheet>
  );
}

function HubRow({ hub }: { hub: Hub }) {
  const { t } = useTranslation('fleet');
  const remove = useRemoveHub();
  const errorText = useErrorText();
  const [mode, setMode] = useState<Mode>('view');

  const back = () => {
    remove.reset();
    setMode('view');
  };

  // The promise, not mutate's callback: the refetched list drops this row before a callback runs.
  const confirm = () =>
    void remove.mutateAsync(hub.id).then(
      () => toast.success(t('manageHubs.removed', { name: hub.name })),
      () => {
        // The mutation keeps the error, which the row shows.
      },
    );

  return (
    <li className="manage-hub">
      <div className="manage-hub-head">
        <span className="manage-hub-name">{hub.name}</span>
        {mode === 'view' && (
          <span className="manage-hub-actions">
            <Button
              size="sm"
              onClick={() => setMode('edit')}
              aria-label={t('manageHubs.editLabel', { name: hub.name })}
            >
              {t('manageHubs.edit')}
            </Button>
            <Button
              size="sm"
              onClick={() => setMode('remove')}
              aria-label={t('manageHubs.removeLabel', { name: hub.name })}
            >
              {t('manageHubs.remove')}
            </Button>
          </span>
        )}
      </div>
      {mode === 'edit' && <HubForm hub={hub} onClose={back} />}
      {mode === 'remove' && (
        <div className="manage-hub-confirm">
          <p>{t('manageHubs.confirm', { name: hub.name })}</p>
          <Button size="sm" onClick={confirm} busy={remove.isPending} disabled={remove.isPending}>
            {t('manageHubs.confirmRemove')}
          </Button>
          <Button size="sm" onClick={back}>
            {t('manageHubs.keep')}
          </Button>
          {remove.isError && (
            <p role="alert" className="form-error">
              {errorText(remove.error, {
                '409:Hub has bikes': 'fleet:manageHubs.errors.bikes',
                '409:Hub on a route': 'fleet:manageHubs.errors.route',
              })}
            </p>
          )}
        </div>
      )}
    </li>
  );
}

function toNumber(value: string): number {
  return value.trim() === '' ? Number.NaN : Number(value.replace(',', '.'));
}

function HubForm({ hub, onClose }: { hub: Hub; onClose: () => void }) {
  const { t } = useTranslation('fleet');
  const update = useUpdateHub();
  const errorText = useErrorText();
  const [values, setValues] = useState({
    name: hub.name,
    latitude: String(hub.latitude),
    longitude: String(hub.longitude),
  });
  const [invalid, setInvalid] = useState<string[]>([]);
  const ids = { name: useId(), latitude: useId(), longitude: useId(), error: useId() };

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const latitude = toNumber(values.latitude);
    const longitude = toNumber(values.longitude);
    const local = [
      ...(values.name.trim() ? [] : ['name']),
      ...(Number.isFinite(latitude) ? [] : ['latitude']),
      ...(Number.isFinite(longitude) ? [] : ['longitude']),
    ];
    setInvalid(local);
    if (local.length > 0) return;
    update.mutate(
      { hubId: hub.id, name: values.name.trim(), latitude, longitude },
      {
        onSuccess: (saved) => {
          onClose();
          toast.success(t('manageHubs.saved', { name: saved.name }));
        },
        onError: (error) => setInvalid(refusedFields(error)),
      },
    );
  };

  const field = (key: keyof typeof values, label: string, numeric = false) => (
    <div className="field">
      <label className="field-label" htmlFor={ids[key]}>
        {label}
      </label>
      <input
        id={ids[key]}
        className={numeric ? 'input num sq' : 'input sq'}
        inputMode={numeric ? 'decimal' : undefined}
        maxLength={numeric ? undefined : 120}
        value={values[key]}
        onChange={(event) => setValues((current) => ({ ...current, [key]: event.target.value }))}
        aria-invalid={invalid.includes(key) || undefined}
        aria-describedby={invalid.includes(key) ? ids.error : undefined}
      />
    </div>
  );

  const firstInvalid = invalid[0];

  return (
    <form className="sheet-form" onSubmit={submit} noValidate>
      {field('name', t('registerHub.name'))}
      <div className="field-row">
        {field('latitude', t('registerHub.latitude'), true)}
        {field('longitude', t('registerHub.longitude'), true)}
      </div>
      {(firstInvalid || update.isError) && (
        <p id={ids.error} role="alert" className="form-error">
          {update.isError && !firstInvalid
            ? errorText(update.error, { '409': 'fleet:registerHub.errors.taken' })
            : t(`registerHub.errors.${firstInvalid}`, {
                defaultValue: t('registerHub.errors.invalid'),
              })}
        </p>
      )}
      <Button type="submit" variant="primary" busy={update.isPending} disabled={update.isPending}>
        {t('manageHubs.save')}
      </Button>
      <Button onClick={onClose}>{t('manageHubs.cancel')}</Button>
    </form>
  );
}
