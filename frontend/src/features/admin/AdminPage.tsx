import { useDeferredValue, useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { toast } from 'sonner';
import { isProblem, ProblemError } from '../../backend/problem';
import { useAccounts, useChangeAccountRoles, useChangeAccountStatus } from '../../backend/queries';
import { ASSIGNABLE_ROLES, type Account, type AccountRole } from '../../backend/types';
import Pagination from '../../components/ui/Pagination';
import { Button, EmptyState, Icon } from '../../components/ui/ui';
import { usePagination } from '../../lib/pagination';
import { useAuth } from '../auth/useAuth';
import AccountRow, { LoadingRows } from './AccountRow';
import NewAccountSheet from './NewAccountSheet';
import './admin.css';

type ChangeError =
  | 'selfLockout'
  | 'guestAccount'
  | 'notAdmin'
  | 'notFound'
  | 'notAssignable'
  | 'unavailable'
  | 'sessionExpired'
  | 'unexpected';

function changeErrorOf(error: unknown): ChangeError {
  if (error instanceof ProblemError && error.status === 409 && error.title === 'Guest account') {
    return 'guestAccount';
  }
  if (isProblem(error, 409)) return 'selfLockout';
  if (isProblem(error, 403)) return 'notAdmin';
  if (isProblem(error, 404)) return 'notFound';
  if (isProblem(error, 400)) return 'notAssignable';
  if (isProblem(error, 503)) return 'unavailable';
  if (isProblem(error, 401)) return 'sessionExpired';
  return 'unexpected';
}

export const ACCOUNTS_PAGE_SIZE = 10;

// Accounts and roles (RIA-113): an admin gives or takes away the staff roles and deactivates or
// reactivates accounts. Their own admin role and account cannot be changed, so an admin never
// locks themself out; the platform refuses it too.
export default function AdminPage() {
  const { t } = useTranslation('admin');
  const { t: tw } = useTranslation('workspaces');
  const { t: tui } = useTranslation('ui');
  const { state } = useAuth();
  const selfId = state.status === 'authenticated' ? state.user.id : null;
  const [search, setSearch] = useState('');
  const deferredSearch = useDeferredValue(search);
  const accounts = useAccounts(deferredSearch);
  const accountsPage = usePagination(accounts.data ?? [], ACCOUNTS_PAGE_SIZE, deferredSearch);
  const changeRoles = useChangeAccountRoles();
  const changeStatus = useChangeAccountStatus();
  const [error, setError] = useState<ChangeError | null>(null);
  const [creating, setCreating] = useState(false);
  const searchId = useId();

  const pendingId =
    (changeRoles.isPending && changeRoles.variables.accountId) ||
    (changeStatus.isPending && changeStatus.variables.accountId) ||
    null;

  const toggleRole = (account: Account, role: AccountRole, checked: boolean) => {
    setError(null);
    const staff = account.roles.filter((r) => ASSIGNABLE_ROLES.includes(r) && r !== role);
    changeRoles.mutate(
      { accountId: account.id, roles: checked ? [...staff, role] : staff },
      {
        onSuccess: () => toast.success(t('saved.roles', { name: account.name })),
        onError: (failure) => setError(changeErrorOf(failure)),
      },
    );
  };

  const setActive = (account: Account, active: boolean, onSettled: () => void) => {
    setError(null);
    changeStatus.mutate(
      { accountId: account.id, active },
      {
        onSuccess: () =>
          toast.success(
            t(active ? 'saved.reactivated' : 'saved.deactivated', { name: account.name }),
          ),
        onError: (failure) => setError(changeErrorOf(failure)),
        onSettled,
      },
    );
  };

  return (
    <div className="admin-page">
      <header className="page-head">
        <h1 className="page-title display">{tw('ACCOUNT_ADMINISTRATION.title')}</h1>
        <p className="page-sub">{t('intro')}</p>
        <Button variant="primary" className="admin-new-account" onClick={() => setCreating(true)}>
          {t('create.open')}
        </Button>
      </header>
      <NewAccountSheet open={creating} onOpenChange={setCreating} />
      <div className="accounts-search">
        <label htmlFor={searchId} className="visually-hidden">
          {t('search')}
        </label>
        <Icon name="search" size={16} />
        <input
          id={searchId}
          type="search"
          className="accounts-search-input sq"
          placeholder={t('searchPlaceholder')}
          value={search}
          onChange={(event) => setSearch(event.target.value)}
        />
      </div>
      {error && (
        <p role="alert" className="form-error">
          {t(`errors.${error}`)}
        </p>
      )}
      {accounts.isError ? (
        <EmptyState
          tone="note"
          title={t('unavailable.title')}
          action={
            <Button size="sm" onClick={() => void accounts.refetch()}>
              {tui('loadError.retry')}
            </Button>
          }
        >
          {t('unavailable.body')}
        </EmptyState>
      ) : (
        <>
          <div className="accounts-scroll">
            <table className="accounts-table" aria-busy={accounts.isLoading}>
              <caption className="visually-hidden">{t('table')}</caption>
              <thead>
                <tr>
                  <th scope="col">{t('columns.account')}</th>
                  <th scope="col">{t('columns.roles')}</th>
                  <th scope="col">{t('columns.otherRoles')}</th>
                  <th scope="col">{t('columns.status')}</th>
                </tr>
              </thead>
              <tbody>
                {accounts.isLoading && <LoadingRows />}
                {accounts.data?.length === 0 && (
                  <tr>
                    <td colSpan={4}>
                      <EmptyState title={t('empty.title')}>{t('empty.body')}</EmptyState>
                    </td>
                  </tr>
                )}
                {accountsPage.items.map((account) => (
                  <AccountRow
                    key={account.id}
                    account={account}
                    isSelf={account.id === selfId}
                    pending={pendingId === account.id}
                    onToggleRole={toggleRole}
                    onSetActive={setActive}
                  />
                ))}
              </tbody>
            </table>
          </div>
          <Pagination
            page={accountsPage.page}
            total={accountsPage.total}
            pageSize={ACCOUNTS_PAGE_SIZE}
            onChange={accountsPage.setPage}
            label={t('table')}
          />
          {!search.trim() && accountsPage.total >= 100 && (
            <p className="muted" role="status">
              {t('firstHundredNote')}
            </p>
          )}
        </>
      )}
    </div>
  );
}
