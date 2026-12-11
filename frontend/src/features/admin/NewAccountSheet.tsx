import { useId, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { toast } from 'sonner';
import { HOTELS } from '../../backend/hotels';
import { useCreateAccount } from '../../backend/queries';
import { CREATABLE_ROLES, type CreatableRole, type CreatedAccount } from '../../backend/types';
import Sheet from '../../components/ui/Sheet';
import { Button } from '../../components/ui/ui';
import { useErrorText } from '../../lib/errors';

interface NewAccountSheetProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

interface Form {
  firstName: string;
  lastName: string;
  email: string;
  role: CreatableRole;
  hotelId: string;
}

const EMPTY: Form = {
  firstName: '',
  lastName: '',
  email: '',
  role: 'OPERATOR',
  hotelId: HOTELS[0].id,
};

const TEXT_FIELDS = [
  { name: 'firstName', type: 'text', maxLength: 100 },
  { name: 'lastName', type: 'text', maxLength: 100 },
  { name: 'email', type: 'email', maxLength: 254 },
] as const;

// Creates a staff or hotel manager account (RIA-1148) and shows its temporary password. Closing
// the sheet forgets the form and the password, which cannot be read again.
export default function NewAccountSheet({ open, onOpenChange }: NewAccountSheetProps) {
  const { t } = useTranslation('admin');
  const create = useCreateAccount();
  const errorText = useErrorText();
  const [form, setForm] = useState<Form>(EMPTY);
  const id = useId();

  const change = (next: boolean) => {
    if (!next) {
      setForm(EMPTY);
      create.reset();
    }
    onOpenChange(next);
  };
  const set = <K extends keyof Form>(name: K, value: Form[K]) =>
    setForm((current) => ({ ...current, [name]: value }));
  const complete = TEXT_FIELDS.every(({ name }) => form[name].trim());

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!complete) return;
    create.mutate({
      firstName: form.firstName.trim(),
      lastName: form.lastName.trim(),
      email: form.email.trim(),
      role: form.role,
      ...(form.role === 'HOTEL_MANAGER' && { hotelId: form.hotelId }),
    });
  };

  return (
    <Sheet open={open} onOpenChange={change} title={t('create.title')}>
      {create.data ? (
        <TemporaryPassword created={create.data} onDone={() => change(false)} />
      ) : (
        <form className="sheet-form" onSubmit={submit} noValidate>
          {TEXT_FIELDS.map(({ name, type, maxLength }) => (
            <div className="field" key={name}>
              <label className="field-label" htmlFor={`${id}-${name}`}>
                {t(`create.${name}`)}
              </label>
              <input
                id={`${id}-${name}`}
                className="input sq"
                type={type}
                maxLength={maxLength}
                autoComplete="off"
                value={form[name]}
                onChange={(event) => set(name, event.target.value)}
              />
            </div>
          ))}
          <div className="field">
            <label className="field-label" htmlFor={`${id}-role`}>
              {t('create.role')}
            </label>
            <select
              id={`${id}-role`}
              className="input sq"
              value={form.role}
              onChange={(event) => set('role', event.target.value as CreatableRole)}
            >
              {CREATABLE_ROLES.map((role) => (
                <option key={role} value={role}>
                  {t(`roles.${role}`)}
                </option>
              ))}
            </select>
          </div>
          {form.role === 'HOTEL_MANAGER' && (
            <div className="field">
              <label className="field-label" htmlFor={`${id}-hotel`}>
                {t('create.hotel')}
              </label>
              <select
                id={`${id}-hotel`}
                className="input sq"
                value={form.hotelId}
                onChange={(event) => set('hotelId', event.target.value)}
              >
                {HOTELS.map((hotel) => (
                  <option key={hotel.id} value={hotel.id}>
                    {hotel.name}
                  </option>
                ))}
              </select>
            </div>
          )}
          {create.isError && (
            <p role="alert" className="form-error">
              {errorText(create.error, {
                '409': 'admin:create.errors.duplicate',
                '400': 'admin:create.errors.invalid',
                '422': 'admin:create.errors.invalid',
              })}
            </p>
          )}
          <Button
            type="submit"
            variant="primary"
            size="lg"
            busy={create.isPending}
            disabled={create.isPending || !complete}
          >
            {t('create.submit')}
          </Button>
        </form>
      )}
    </Sheet>
  );
}

function TemporaryPassword({ created, onDone }: { created: CreatedAccount; onDone: () => void }) {
  const { t } = useTranslation('admin');
  const { name } = created.account;

  const copy = async () => {
    try {
      await navigator.clipboard.writeText(created.temporaryPassword);
      toast.success(t('create.copied'));
    } catch {
      // No clipboard permission, or a page not served over HTTPS.
      toast.error(t('create.copyFailed'));
    }
  };

  return (
    <div className="sheet-form">
      <p role="status">{t('create.done', { name })}</p>
      <div className="field">
        <span className="field-label">{t('create.password')}</span>
        <code className="temporary-password sq" data-testid="temporary-password">
          {created.temporaryPassword}
        </code>
        <p className="field-hint">{t('create.once', { name })}</p>
      </div>
      <Button onClick={() => void copy()}>{t('create.copy')}</Button>
      <Button variant="primary" size="lg" onClick={onDone}>
        {t('create.close')}
      </Button>
    </div>
  );
}
