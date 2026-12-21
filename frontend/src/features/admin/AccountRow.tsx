import { useEffect, useId, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { ASSIGNABLE_ROLES, type Account, type AccountRole } from '../../backend/types';
import { Button, Skeleton } from '../../components/ui/ui';

// 'status': the status button shown once the platform has answered a status change.
type FocusTarget = 'deactivate' | 'confirm' | 'status' | 'adminBox' | 'adminConfirm';

interface AccountRowProps {
  account: Account;
  /** The logged-in admin's own account: their admin role and status cannot be changed. */
  isSelf: boolean;
  /** A change of this account is waiting for the platform's answer. */
  pending: boolean;
  onToggleRole: (account: Account, role: AccountRole, checked: boolean) => void;
  /** Changes the status; onSettled runs once the platform has answered, success or failure. */
  onSetActive: (account: Account, active: boolean, onSettled: () => void) => void;
}

// One account in the admin's table (RIA-113): a checkbox per staff role, the other roles as
// read-only pills, and its status, with deactivation asked to be confirmed.
export default function AccountRow({
  account,
  isSelf,
  pending,
  onToggleRole,
  onSetActive,
}: AccountRowProps) {
  const { t } = useTranslation('admin');
  const guestNoteId = useId();
  const [confirming, setConfirming] = useState(false);
  // Giving the admin role is asked to be confirmed, as deactivation is (RIA-4186).
  const [confirmingAdmin, setConfirmingAdmin] = useState(false);
  const adminBox = useRef<HTMLInputElement>(null);
  const adminConfirm = useRef<HTMLButtonElement>(null);
  // Pressing a status button unmounts it, so the button that replaces it takes the keyboard focus
  // (WCAG 2.4.3). After a status change the focus goes, once the platform has answered, to the
  // status button then shown: "Reactivate" on success, "Deactivate" again on failure. Nothing
  // moves focus on the first render of the page.
  const focusNext = useRef<FocusTarget | null>(null);
  const [, setAnswers] = useState(0);
  const buttons = {
    deactivate: useRef<HTMLButtonElement>(null),
    confirm: useRef<HTMLButtonElement>(null),
    reactivate: useRef<HTMLButtonElement>(null),
  };
  useEffect(() => {
    const target = focusNext.current;
    if (!target) return;
    let button: HTMLElement | null;
    if (target === 'adminBox') button = adminBox.current;
    else if (target === 'adminConfirm') button = adminConfirm.current;
    else {
      button = (
        target === 'status'
          ? buttons[account.active ? 'deactivate' : 'reactivate']
          : buttons[target]
      ).current;
    }
    if (button) {
      focusNext.current = null;
      button.focus();
    }
  });
  const showConfirmation = (show: boolean, next: FocusTarget | null) => {
    focusNext.current = next;
    setConfirming(show);
  };
  const showAdminConfirmation = (show: boolean, next: FocusTarget | null) => {
    focusNext.current = next;
    setConfirmingAdmin(show);
  };
  const changeRole = (role: AccountRole, checked: boolean) => {
    // While a change is saved the boxes stay enabled, so the keyboard focus is not lost; a second
    // change waits for the answer (RIA-4185).
    if (pending) return;
    if (role === 'ADMIN' && checked) {
      showAdminConfirmation(true, 'adminConfirm');
      return;
    }
    onToggleRole(account, role, checked);
  };
  const isGuest = account.roles.includes('GUEST');
  const setActive = (active: boolean) => {
    onSetActive(account, active, () => {
      focusNext.current = 'status';
      setAnswers((count) => count + 1);
    });
  };
  const otherRoles = account.roles.filter((role) => !ASSIGNABLE_ROLES.includes(role));

  return (
    <tr className={account.active ? undefined : 'is-inactive'} aria-busy={pending || undefined}>
      <th scope="row">
        <span className="account-cell">
          <span className="account-name">
            <span>{account.name}</span>
            {isSelf && <span className="pill pill-action">{t('you')}</span>}
          </span>
          <span className="account-sub">
            {account.username} · {account.email ?? t('noEmail')}
          </span>
        </span>
      </th>
      <td>
        <fieldset className="account-roles">
          <legend className="visually-hidden">{t('rolesOf', { name: account.name })}</legend>
          {ASSIGNABLE_ROLES.map((role) => (
            <label key={role} className="account-role">
              <input
                type="checkbox"
                ref={role === 'ADMIN' ? adminBox : undefined}
                checked={account.roles.includes(role)}
                disabled={
                  (isSelf && role === 'ADMIN') || (isGuest && !account.roles.includes(role))
                }
                aria-describedby={isGuest ? guestNoteId : undefined}
                onChange={(event) => changeRole(role, event.target.checked)}
              />
              {t(`roles.${role}`)}
            </label>
          ))}
          {isGuest && (
            <span id={guestNoteId} className="visually-hidden">
              {t('guestNoStaff')}
            </span>
          )}
          {confirmingAdmin && (
            <>
              <Button
                size="sm"
                variant="primary"
                ref={adminConfirm}
                onClick={() => {
                  showAdminConfirmation(false, 'adminBox');
                  onToggleRole(account, 'ADMIN', true);
                }}
              >
                {t('actions.confirmAdmin')}
              </Button>
              <Button
                size="sm"
                variant="ghost"
                onClick={() => showAdminConfirmation(false, 'adminBox')}
              >
                {t('actions.cancel')}
              </Button>
            </>
          )}
        </fieldset>
      </td>
      <td>
        <span className="account-other-roles">
          {otherRoles.map((role) => (
            <span key={role} className="pill pill-muted">
              {t(`roles.${role}`)}
            </span>
          ))}
        </span>
      </td>
      <td>
        <span className="account-status">
          <span className={`pill ${account.active ? 'pill-ok' : 'pill-warn'}`}>
            {t(account.active ? 'status.active' : 'status.inactive')}
          </span>
          {!isSelf && account.active && !confirming && (
            <Button
              size="sm"
              variant="ghost"
              disabled={pending}
              ref={buttons.deactivate}
              aria-label={t('actions.deactivateNamed', { name: account.name })}
              onClick={() => showConfirmation(true, 'confirm')}
            >
              {t('actions.deactivate')}
            </Button>
          )}
          {!isSelf && account.active && confirming && (
            <>
              <Button
                size="sm"
                variant="primary"
                ref={buttons.confirm}
                onClick={() => {
                  showConfirmation(false, null);
                  setActive(false);
                }}
              >
                {t('actions.confirmDeactivate')}
              </Button>
              <Button
                size="sm"
                variant="ghost"
                onClick={() => showConfirmation(false, 'deactivate')}
              >
                {t('actions.cancel')}
              </Button>
            </>
          )}
          {!account.active && (
            <Button
              size="sm"
              variant="secondary"
              busy={pending}
              disabled={pending}
              ref={buttons.reactivate}
              aria-label={t('actions.reactivateNamed', { name: account.name })}
              onClick={() => {
                setActive(true);
              }}
            >
              {t('actions.reactivate')}
            </Button>
          )}
        </span>
      </td>
    </tr>
  );
}

export function LoadingRows() {
  return (
    <>
      {[0, 1, 2].map((i) => (
        <tr key={i}>
          <td>
            <Skeleton width="60%" height={14} />
          </td>
          <td>
            <Skeleton width="80%" height={14} />
          </td>
          <td>
            <Skeleton width={60} height={14} />
          </td>
          <td>
            <Skeleton width={70} height={14} />
          </td>
        </tr>
      ))}
    </>
  );
}
