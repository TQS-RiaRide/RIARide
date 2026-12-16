import { useId, useRef, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { toast } from 'sonner';
import { useAddStay } from '../../backend/queries';
import { Button } from '../../components/ui/ui';
import { useErrorText } from '../../lib/errors';
import { normalizeStayCode } from '../../lib/stayCode';
import { stayStartOptions } from '../../lib/stayStart';

// RIA-1142: a returning guest, whose stay has ended, adds the stay of the new visit with the code
// from the front desk and keeps the same account (BR1).
export default function NewStayCard() {
  const { t, i18n } = useTranslation('guest');
  const errorText = useErrorText();
  const add = useAddStay();
  const titleId = useId();
  const codeId = useId();
  const hintId = useId();
  const errorId = useId();
  const input = useRef<HTMLInputElement>(null);
  const [code, setCode] = useState('');
  const [error, setError] = useState<string | null>(null);

  const refuse = (message: string) => {
    setError(message);
    input.current?.focus();
  };

  const onSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const stayCode = normalizeStayCode(code);
    if (stayCode === '') {
      refuse(t('newStay.errors.required'));
      return;
    }
    setError(null);
    add.mutate(stayCode, {
      onSuccess: () => toast.success(t('newStay.added')),
      onError: (failure) =>
        refuse(
          errorText(
            failure,
            {
              '422:Stay already ended': 'guest:newStay.errors.ended',
              '422:Stay not started': 'guest:newStay.errors.notStarted',
              '409:Current stay not ended': 'guest:newStay.errors.notEnded',
              // Another account took the code at the same moment.
              '409': 'guest:newStay.errors.unknown',
              '422': 'guest:newStay.errors.unknown',
              '400': 'guest:newStay.errors.unknown',
            },
            stayStartOptions(failure, i18n.language),
          ),
        ),
    });
  };

  return (
    <section className="stay-card sq" aria-labelledby={titleId}>
      <h2 id={titleId} className="stay-title display">
        {t('newStay.title')}
      </h2>
      <p className="stay-body">{t('newStay.body')}</p>
      <form className="stay-form" onSubmit={onSubmit} noValidate>
        <div className="field">
          <label className="field-label" htmlFor={codeId}>
            {t('newStay.code')}
          </label>
          <input
            id={codeId}
            ref={input}
            className="input input-code sq"
            name="stayCode"
            value={code}
            onChange={(event) => {
              setCode(event.target.value);
              setError(null);
            }}
            autoComplete="one-time-code"
            autoCapitalize="characters"
            spellCheck={false}
            maxLength={32}
            aria-invalid={error ? true : undefined}
            aria-describedby={error ? `${hintId} ${errorId}` : hintId}
          />
          <p id={hintId} className="field-hint">
            {t('newStay.hint')}
          </p>
        </div>
        {error && (
          <p id={errorId} role="alert" className="form-error">
            {error}
          </p>
        )}
        <Button
          type="submit"
          variant="primary"
          size="lg"
          busy={add.isPending}
          disabled={add.isPending}
        >
          {add.isPending ? t('newStay.sending') : t('newStay.submit')}
        </Button>
      </form>
    </section>
  );
}
