import { useId } from 'react';
import { useTranslation } from 'react-i18next';
import {
  LANGUAGE_NAMES,
  SUPPORTED_LANGUAGES,
  isSupportedLanguage,
  type Language,
} from '../i18n/config';
import './language-switcher.css';

// A labelled select: keyboard and screen-reader friendly, and it scales if
// more languages are added. Each option shows the language in its own name.
// `onChange` replaces the switch inside the app, for pages that change language elsewhere
// (Keycloak's login pages reload in the chosen language).
export default function LanguageSwitcher({
  tone = 'ink',
  compact = false,
  onChange,
}: {
  tone?: 'ink' | 'on-ink';
  compact?: boolean;
  onChange?: (language: Language) => void;
}) {
  const { t, i18n } = useTranslation();
  const id = useId();
  const current = isSupportedLanguage(i18n.resolvedLanguage) ? i18n.resolvedLanguage : 'en';

  return (
    <div className={`language-switcher language-${tone} ${compact ? 'language-compact' : ''}`}>
      <label htmlFor={id} className={compact ? 'visually-hidden' : 'language-label'}>
        {t('language.label')}
      </label>
      <div className="language-control">
        <svg
          className="language-icon"
          viewBox="0 0 24 24"
          width="16"
          height="16"
          fill="none"
          stroke="currentColor"
          strokeWidth="1.8"
          strokeLinecap="round"
          strokeLinejoin="round"
          aria-hidden="true"
        >
          <circle cx="12" cy="12" r="9" />
          <path d="M3 12h18" />
          <path d="M12 3a14 14 0 0 1 0 18" />
          <path d="M12 3a14 14 0 0 0 0 18" />
        </svg>
        <select
          id={id}
          className="language-select sq"
          value={current}
          onChange={(event) => {
            const language = event.target.value;
            if (!isSupportedLanguage(language)) return;
            if (onChange) onChange(language);
            else void i18n.changeLanguage(language);
          }}
        >
          {SUPPORTED_LANGUAGES.map((language) => (
            <option key={language} value={language} lang={language}>
              {compact ? language.toUpperCase() : LANGUAGE_NAMES[language]}
            </option>
          ))}
        </select>
      </div>
    </div>
  );
}
