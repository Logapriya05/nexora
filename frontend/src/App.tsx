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
import { Icon, type IconName } from './Icon'
import logoOnDark from './assets/logo-on-dark.png'

type Tab = 'catalog' | 'listings' | 'following' | 'lists' | 'alerts' | 'review' | 'feeds' | 'import' | 'sources' | 'categories' | 'users' | 'account' | 'audit' | 'login'

function canOpen(tab: Tab, user: User | null): boolean {
  if (tab === 'review') return user !== null && (user.roles.includes('REVIEWER') || user.roles.includes('ADMIN'))
  if (tab === 'feeds') return user !== null && user.roles.includes('PARTNER')
  if (tab === 'import' || tab === 'sources' || tab === 'categories' || tab === 'users' || tab === 'audit') return user !== null && user.roles.includes('ADMIN')
  return true
}

type View = { id: Tab; label: string; icon: IconName; about: string }

const SHOP: View[] = [
  { id: 'catalog', label: 'Catalog', icon: 'catalog', about: 'Search products and compare what every store asks for them.' },
  { id: 'listings', label: 'Listings', icon: 'listings', about: 'Every offer as the seller wrote it, with its match status and price history.' },
  { id: 'following', label: 'Following', icon: 'following', about: 'Products you keep an eye on.' },
  { id: 'lists', label: 'Shopping lists', icon: 'lists', about: 'Find the cheapest way to buy everything on a list, fees and coupons included.' },
  { id: 'alerts', label: 'Price alerts', icon: 'alerts', about: 'Know when a price reaches your target.' },
]
const MANAGE: View[] = [
  { id: 'review', label: 'Review queue', icon: 'review', about: 'Listings the matcher was not sure about.' },
  { id: 'feeds', label: 'My feeds', icon: 'import', about: 'Upload your price files and see what happened to every row.' },
  { id: 'import', label: 'Import CSV', icon: 'import', about: 'Upload price files and see what happened to every row.' },
  { id: 'sources', label: 'Sources', icon: 'sources', about: 'Where prices come from and how current they are.' },
  { id: 'categories', label: 'Categories', icon: 'categories', about: 'How the catalog is organised.' },
  { id: 'users', label: 'Users', icon: 'users', about: 'Roles and account status.' },
  { id: 'audit', label: 'Audit trail', icon: 'audit', about: 'Who changed what, newest first.' },
]
const ACCOUNT = { label: 'Your account', about: 'Your name, shopping preferences and password.' }

/** Only what is worth showing; the backend enforces roles on every request. */
function menuFor(user: User | null): { title: string; views: View[] }[] {
  return [
    { title: 'Shop', views: SHOP },
    { title: 'Manage', views: MANAGE.filter((v) => canOpen(v.id, user)) },
  ].filter((group) => group.views.length > 0)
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

  const page = tab === 'account' ? ACCOUNT : [...SHOP, ...MANAGE].find((v) => v.id === tab)

  return (
    <div className="app">
      <div className="side">
        <img className="logo" src={logoOnDark} alt="NEXORA" width="480" height="101" />
        <nav aria-label="Views">
          {menuFor(user).map((group) => (
            <div key={group.title} className="menu-group">
              <p className="menu-title">{group.title}</p>
              {group.views.map((v) => (
                <button
                  key={v.id}
                  type="button"
                  className={v.id === tab ? 'menu-item active' : 'menu-item'}
                  aria-current={v.id === tab ? 'page' : undefined}
                  onClick={() => setTab(v.id)}
                >
                  <Icon name={v.icon} />
                  {v.label}
                  {v.id === 'alerts' && user && unread > 0 && (
                    <span className="count" aria-label={`${unread} unread`}>
                      {unread}
                    </span>
                  )}
                </button>
              ))}
            </div>
          ))}
        </nav>
      </div>

      <div className="content">
        <header className="topbar">
          <p className="notice">
            <strong>Demo data.</strong> All brands, stores and prices shown here are synthetic.
          </p>
          {checked && (
            <div className="account">
              {user ? (
                <>
                  <button type="button" className="profile" title="Your account" onClick={() => setTab('account')}>
                    <span className="avatar" aria-hidden="true">
                      {user.displayName.trim().charAt(0).toUpperCase()}
                    </span>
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
        {page && !needsLogin && (
          <div className="page-head">
            <h1>{page.label}</h1>
            <p>{page.about}</p>
          </div>
        )}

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
    </div>
  )
}
