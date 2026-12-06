import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { ASSIGNABLE_ROLES, type Account, type AccountRole } from '../../backend/types';
import { Button, Skeleton } from '../../components/ui/ui';

interface AccountRowProps {
  account: Account;
  /** The logged-in admin's own account: their admin role and status cannot be changed. */
  isSelf: boolean;
  /** A change of this account is waiting for the platform's answer. */
  pending: boolean;
  onToggleRole: (account: Account, role: AccountRole, checked: boolean) => void;
  onSetActive: (account: Account, active: boolean) => void;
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
  const [confirming, setConfirming] = useState(false);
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
        <fieldset className="account-roles" disabled={pending}>
          <legend className="visually-hidden">{t('rolesOf', { name: account.name })}</legend>
          {ASSIGNABLE_ROLES.map((role) => (
            <label key={role} className="account-role">
              <input
                type="checkbox"
                checked={account.roles.includes(role)}
                disabled={isSelf && role === 'ADMIN'}
                onChange={(event) => onToggleRole(account, role, event.target.checked)}
              />
              {t(`roles.${role}`)}
            </label>
          ))}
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
              onClick={() => setConfirming(true)}
            >
              {t('actions.deactivate')}
            </Button>
          )}
          {!isSelf && account.active && confirming && (
            <>
              <Button
                size="sm"
                variant="primary"
                onClick={() => {
                  setConfirming(false);
                  onSetActive(account, false);
                }}
              >
                {t('actions.confirmDeactivate')}
              </Button>
              <Button size="sm" variant="ghost" onClick={() => setConfirming(false)}>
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
              onClick={() => onSetActive(account, true)}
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
        <tr key={i} aria-hidden="true">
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
