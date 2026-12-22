import { useCallback, useEffect, useState } from 'react'
import { fetchSession, fetchUnreadCount, logout, setSessionLostHandler, type User } from './api'
import { AccountView } from './AccountView'
import { AlertsView } from './AlertsView'
import { AuditView } from './AuditView'
import { AuthPanel } from './AuthPanel'
import { CatalogView } from './CatalogView'
import { FollowedView } from './FollowedView'
import { ImportView } from './ImportView'
import { ListingsView } from './ListingsView'
import { ListsView } from './ListsView'
import { ReviewView } from './ReviewView'
import { SourcesView } from './SourcesView'
import { UsersView } from './UsersView'
import { CategoriesView } from './CategoriesView'

type Tab = 'catalog' | 'listings' | 'following' | 'lists' | 'alerts' | 'review' | 'feeds' | 'import' | 'sources' | 'categories' | 'users' | 'account' | 'audit' | 'login'

function canOpen(tab: Tab, user: User | null): boolean {
  if (tab === 'review') return user !== null && (user.roles.includes('REVIEWER') || user.roles.includes('ADMIN'))
  if (tab === 'feeds') return user !== null && user.roles.includes('PARTNER')
  if (tab === 'import' || tab === 'sources' || tab === 'categories' || tab === 'users' || tab === 'audit') return user !== null && user.roles.includes('ADMIN')
  return true
}

/** Only what is worth showing; the backend enforces roles on every request. */
function tabsFor(user: User | null): { id: Tab; label: string }[] {
  return [
    { id: 'catalog', label: 'Catalog' },
    { id: 'listings', label: 'Listings' },
    { id: 'following', label: 'Following' },
    { id: 'lists', label: 'Shopping lists' },
    { id: 'alerts', label: 'Price alerts' },
    ...(canOpen('review', user) ? [{ id: 'review' as const, label: 'Review queue' }] : []),
    ...(canOpen('feeds', user) ? [{ id: 'feeds' as const, label: 'My feeds' }] : []),
    ...(canOpen('import', user) ? [{ id: 'import' as const, label: 'Import CSV' }] : []),
    ...(canOpen('sources', user) ? [{ id: 'sources' as const, label: 'Sources' }] : []),
    ...(canOpen('categories', user) ? [{ id: 'categories' as const, label: 'Categories' }] : []),
    ...(canOpen('users', user) ? [{ id: 'users' as const, label: 'Users' }] : []),
    ...(canOpen('audit', user) ? [{ id: 'audit' as const, label: 'Audit trail' }] : []),
  ]
}

export default function App() {
  const [tab, setTab] = useState<Tab>('catalog')
  const [user, setUser] = useState<User | null>(null)
  const [checked, setChecked] = useState(false)
  const [unread, setUnread] = useState(0)
  const [alertVersion, setAlertVersion] = useState(0)
  const [logoutError, setLogoutError] = useState<string | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    setSessionLostHandler(() => setUser(null))
    fetchSession(controller.signal)
      .then(setUser)
      .catch(() => {}) // the catalog view reports an unreachable backend
      .finally(() => {
        if (!controller.signal.aborted) setChecked(true)
      })
    return () => controller.abort()
  }, [])

  // Refreshed on every tab change and alert change; there is no background polling.
  useEffect(() => {
    if (!user) return
    const controller = new AbortController()
    fetchUnreadCount(controller.signal)
      .then(setUnread)
      .catch(() => {}) // only a badge; the alerts tab reports real errors
    return () => controller.abort()
  }, [user, tab, alertVersion])

  const alertsChanged = useCallback(() => setAlertVersion((v) => v + 1), [])

  async function handleLogout() {
    setLogoutError(null)
    try {
      await logout()
      setUser(null)
      setUnread(0)
      setTab('catalog')
    } catch (e) {
      setLogoutError((e as Error).message)
    }
  }

  const needsLogin = user === null && (tab === 'following' || tab === 'lists' || tab === 'alerts' || tab === 'account' || tab === 'login' || !canOpen(tab, null))

  return (
    <div className="app">
      <header>
        <h1>NEXORA</h1>
        <p className="tagline">Price intelligence and shopping optimization</p>
        {checked && (
          <div className="account">
            {user ? (
              <>
                <button type="button" className="link" title="Your account" onClick={() => setTab('account')}>
                  {user.displayName}
                </button>
                <button type="button" className="secondary" onClick={handleLogout}>
                  Log out
                </button>
              </>
            ) : (
              <button type="button" onClick={() => setTab('login')}>
                Log in
              </button>
            )}
          </div>
        )}
      </header>

      {logoutError && (
        <p className="error" role="alert">
          {logoutError}
        </p>
      )}
      <p className="notice">Demo data: all brands, stores and prices shown here are synthetic.</p>

      <nav className="tabs" aria-label="Views">
        {tabsFor(user).map((t) => (
          <button
            key={t.id}
            type="button"
            className={t.id === tab ? 'tab active' : 'tab'}
            aria-current={t.id === tab ? 'page' : undefined}
            onClick={() => setTab(t.id)}
          >
            {t.label}
            {t.id === 'alerts' && user && unread > 0 && (
              <span className="count" aria-label={`${unread} unread`}>
                {unread}
              </span>
            )}
          </button>
        ))}
      </nav>

      {tab === 'catalog' && <CatalogView onAlertCreated={user ? alertsChanged : undefined} />}
      {tab === 'listings' && <ListingsView />}
      {user && tab === 'following' && <FollowedView key={user.id} onAlertCreated={alertsChanged} />}
      {user && tab === 'lists' && <ListsView key={user.id} />}
      {user && tab === 'alerts' && <AlertsView key={user.id} onChanged={alertsChanged} />}
      {user && tab === 'review' && <ReviewView />}
      {user && tab === 'import' && <ImportView key="admin" area="admin" />}
      {user && tab === 'feeds' && <ImportView key="partner" area="partner" />}
      {user && tab === 'sources' && <SourcesView />}
      {user && tab === 'categories' && <CategoriesView />}
      {user && tab === 'users' && <UsersView ownId={user.id} />}
      {user && tab === 'account' && <AccountView key={user.id} onRenamed={(displayName) => setUser({ ...user, displayName })} />}
      {user && tab === 'audit' && <AuditView />}
      {checked && needsLogin && (
        <AuthPanel
          onLogin={(loggedIn) => {
            setUser(loggedIn)
            if (tab === 'login') setTab('lists')
            else if (!canOpen(tab, loggedIn)) setTab('catalog')
          }}
        />
      )}
    </div>
  )
}
