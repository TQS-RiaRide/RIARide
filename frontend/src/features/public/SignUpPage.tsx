import { useId, useRef, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, Navigate } from 'react-router';
import { toast } from 'sonner';
import { PATHS } from '../../app/paths';
import { useBackend } from '../../backend/BackendContext';
import { Button } from '../../components/ui/ui';
import { isSupportedLanguage } from '../../i18n/config';
import { ProblemError } from '../../backend/problem';
import { refusedFields, useErrorText } from '../../lib/errors';
import { stayStartOptions } from '../../lib/stayStart';
import { useAuth } from '../auth/useAuth';
import Wordmark from '../shell/Wordmark';
import './public.css';

type Field = 'email' | 'password' | 'stayCode';

// In the order they appear on the form, so the first one to fix is the first one reached.
const FIELDS: readonly Field[] = ['stayCode', 'email', 'password'];

const MIN_PASSWORD = 8;

// Stay codes are 8 characters with no separators (the backend's StayCode); a guest may still type
// them with spaces or hyphens, or in lower case.
function normalizeStayCode(value: string): string {
  return value.replace(/[\s-]/g, '').toUpperCase();
}

// Refusals of the code itself, which the backend answers without naming a field.
const STAY_CODE_REFUSALS = new Set(['Invalid stay code', 'Stay already ended', 'Stay not started']);

/**
 * Something before an @, and after it a domain with a dot that is neither first nor last; no
 * spaces. A linear scan, where a regular expression would backtrack on long input.
 */
function looksLikeEmail(value: string): boolean {
  if (/\s/.test(value)) return false;
  const at = value.indexOf('@');
  const dot = value.lastIndexOf('.');
  return at > 0 && dot > at + 1 && dot < value.length - 1;
}

// A guest signs up with an email, a password and the stay code the front desk gave them (BR1).
// The code field accepts one-time-code autofill, so a code that arrives by SMS fills itself.
export default function SignUpPage() {
  const { t, i18n } = useTranslation('landing');
  const backend = useBackend();
  const errorText = useErrorText();
  const { state, login, signInAs } = useAuth();
  const ids = {
    email: useId(),
    password: useId(),
    passwordHint: useId(),
    code: useId(),
    codeHint: useId(),
    error: useId(),
    fieldError: { stayCode: useId(), email: useId(), password: useId() },
  };
  const inputs = useRef<Partial<Record<Field, HTMLInputElement | null>>>({});
  const [values, setValues] = useState({ email: '', password: '', stayCode: '' });
  const [invalid, setInvalid] = useState<Field[]>([]);
  // A message under each field the form itself refused; a refusal from the backend goes in
  // `error`, announced once for the whole form.
  const [fieldErrors, setFieldErrors] = useState<Partial<Record<Field, string>>>({});
  const [error, setError] = useState<string | null>(null);
  const [sending, setSending] = useState(false);

  if (state.status === 'authenticated') return <Navigate to={PATHS.home} replace />;

  const isValid: Record<Field, boolean> = {
    stayCode: normalizeStayCode(values.stayCode) !== '',
    email: looksLikeEmail(values.email.trim()),
    password: values.password.length >= MIN_PASSWORD,
  };

  const focusFirst = (fields: readonly Field[]) => {
    const first = FIELDS.find((field) => fields.includes(field));
    if (first) inputs.current[first]?.focus();
  };

  const onSubmit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const fields = FIELDS.filter((field) => !isValid[field]);
    setInvalid(fields);
    setFieldErrors(
      Object.fromEntries(fields.map((field) => [field, t(`signUpForm.errors.${field}`)])),
    );
    setError(null);
    if (fields.length > 0) {
      focusFirst(fields);
      return;
    }
    setSending(true);
    const email = values.email.trim();
    try {
      await backend.signUpGuest({
        email,
        password: values.password,
        stayCode: normalizeStayCode(values.stayCode),
        locale: isSupportedLanguage(i18n.resolvedLanguage) ? i18n.resolvedLanguage : 'en',
      });
      toast.success(t('signUpForm.created'));
      if (signInAs) signInAs('guest');
      else login({ loginHint: email });
    } catch (failure) {
      const named = refusedFields(failure).filter((f): f is Field => FIELDS.includes(f as Field));
      const refused =
        named.length === 0 &&
        failure instanceof ProblemError &&
        STAY_CODE_REFUSALS.has(failure.title)
          ? (['stayCode'] as Field[])
          : named;
      setInvalid(refused);
      focusFirst(refused);
      setError(
        errorText(
          failure,
          {
            '422:Invalid stay code': 'landing:signUpForm.errors.stayCodeUnknown',
            '422:Stay already ended': 'landing:signUpForm.errors.stayEnded',
            '422:Stay not started': 'landing:signUpForm.errors.stayNotStarted',
            '422:Account details rejected': 'landing:signUpForm.errors.invalid',
            '409': 'landing:signUpForm.errors.taken',
            '422': 'landing:signUpForm.errors.stayCodeUnknown',
            '400': refused[0]
              ? `landing:signUpForm.errors.${refused[0]}`
              : 'landing:signUpForm.errors.invalid',
          },
          stayStartOptions(failure, i18n.language),
        ),
      );
    } finally {
      setSending(false);
    }
  };

  // Editing a field takes back what was said about it; the next submit checks it again.
  const set = (field: Field) => (event: { target: { value: string } }) => {
    setValues((current) => ({ ...current, [field]: event.target.value }));
    setInvalid((current) => current.filter((f) => f !== field));
    setFieldErrors((current) =>
      Object.fromEntries(Object.entries(current).filter(([name]) => name !== field)),
    );
  };
  const describedBy = (field: Field, hint?: string) =>
    [
      hint,
      fieldErrors[field] ? ids.fieldError[field] : undefined,
      error && invalid.includes(field) ? ids.error : undefined,
    ]
      .filter(Boolean)
      .join(' ') || undefined;
  const fieldError = (field: Field) =>
    fieldErrors[field] && (
      <p id={ids.fieldError[field]} className="field-error">
        {fieldErrors[field]}
      </p>
    );
  const ref = (field: Field) => (element: HTMLInputElement | null) => {
    inputs.current[field] = element;
  };

  return (
    <main className="auth-page">
      <Link to={PATHS.home} className="auth-back" viewTransition>
        <Wordmark />
      </Link>
      <section className="auth-card sq" aria-labelledby="sign-up-title">
        <h1 id="sign-up-title" className="auth-title display">
          {t('signUpForm.title')}
        </h1>
        <form className="auth-form" onSubmit={(event) => void onSubmit(event)} noValidate>
          <div className="field">
            <label className="field-label" htmlFor={ids.code}>
              {t('signUpForm.stayCode')}
            </label>
            <input
              id={ids.code}
              ref={ref('stayCode')}
              className="input input-code sq"
              name="stayCode"
              value={values.stayCode}
              onChange={set('stayCode')}
              autoComplete="one-time-code"
              autoCapitalize="characters"
              spellCheck={false}
              maxLength={32}
              aria-invalid={invalid.includes('stayCode') || undefined}
              aria-describedby={describedBy('stayCode', ids.codeHint)}
            />
            <p id={ids.codeHint} className="field-hint">
              {t('signUpForm.stayCodeHint')}
            </p>
            {fieldError('stayCode')}
          </div>
          <div className="field">
            <label className="field-label" htmlFor={ids.email}>
              {t('signUpForm.email')}
            </label>
            <input
              id={ids.email}
              ref={ref('email')}
              className="input sq"
              type="email"
              name="email"
              value={values.email}
              onChange={set('email')}
              autoComplete="email"
              inputMode="email"
              spellCheck={false}
              maxLength={254}
              aria-invalid={invalid.includes('email') || undefined}
              aria-describedby={describedBy('email')}
            />
            {fieldError('email')}
          </div>
          <div className="field">
            <label className="field-label" htmlFor={ids.password}>
              {t('signUpForm.password')}
            </label>
            <input
              id={ids.password}
              ref={ref('password')}
              className="input sq"
              type="password"
              name="password"
              value={values.password}
              onChange={set('password')}
              autoComplete="new-password"
              minLength={MIN_PASSWORD}
              maxLength={128}
              aria-invalid={invalid.includes('password') || undefined}
              aria-describedby={describedBy('password', ids.passwordHint)}
            />
            <p id={ids.passwordHint} className="field-hint">
              {t('signUpForm.passwordHint', { count: MIN_PASSWORD })}
            </p>
            {fieldError('password')}
          </div>
          {error && (
            <p id={ids.error} role="alert" className="form-error">
              {error}
            </p>
          )}
          <Button type="submit" variant="primary" size="lg" busy={sending} disabled={sending}>
            {sending ? t('signUpForm.sending') : t('signUpForm.submit')}
          </Button>
        </form>
      </section>
      <p className="auth-alt">
        {t('signUpForm.haveAccount')}{' '}
        <button type="button" className="landing-staff-link" onClick={() => login()}>
          {t('signUpForm.logIn')}
        </button>
      </p>
    </main>
  );
}
