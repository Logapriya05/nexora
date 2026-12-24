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
import { MandiView } from './MandiView'
import { ReviewView } from './ReviewView'
import { SourcesView } from './SourcesView'
import { UsersView } from './UsersView'
import { HomeView } from './HomeView'
import { ProductView } from './ProductView'
import { goTo, hrefTo, useRoute } from './route'
import { CategoriesView } from './CategoriesView'
import { Icon, type IconName } from './Icon'
import logoOnDark from './assets/logo-on-dark.png'

type Tab = 'home' | 'product' | 'search' | 'catalog' | 'listings' | 'mandi' | 'following' | 'lists' | 'alerts' | 'review' | 'feeds' | 'import' | 'sources' | 'categories' | 'users' | 'account' | 'audit' | 'login'

function canOpen(tab: Tab, user: User | null): boolean {
  if (tab === 'review') return user !== null && (user.roles.includes('REVIEWER') || user.roles.includes('ADMIN'))
  if (tab === 'feeds') return user !== null && user.roles.includes('PARTNER')
  if (tab === 'import' || tab === 'sources' || tab === 'categories' || tab === 'users' || tab === 'audit') return user !== null && user.roles.includes('ADMIN')
  return true
}

type View = { id: Tab; label: string; icon: IconName; about: string }

const SHOP: View[] = [
  { id: 'home', label: 'Home', icon: 'home', about: '' },
  { id: 'lists', label: 'Shopping lists', icon: 'lists', about: 'Find the cheapest way to buy everything on a list, delivery, fees and coupons included.' },
  { id: 'catalog', label: 'Catalog', icon: 'catalog', about: 'Compare what every store asks for the same product.' },
  { id: 'following', label: 'Following', icon: 'following', about: 'Products you keep an eye on.' },
  { id: 'alerts', label: 'Price alerts', icon: 'alerts', about: 'Know when a price reaches your target.' },
]
const MORE: View[] = [
  { id: 'listings', label: 'Listings', icon: 'listings', about: 'Every offer as the seller wrote it, with its match status and price history.' },
  { id: 'mandi', label: 'Government prices', icon: 'mandi', about: 'Real wholesale prices from India’s markets (mandis), published every day by the government.' },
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
const OTHER_TABS: Tab[] = ['product', 'search', 'account', 'login']

/** An unknown address opens the start page. */
function tabOf(view: string): Tab {
  return [...SHOP, ...MORE, ...MANAGE].find((v) => v.id === view)?.id ?? OTHER_TABS.find((t) => t === view) ?? 'home'
}

const ACCOUNT = { label: 'Your account', about: 'Your name, shopping preferences, password and data.' }

/** Only what is worth showing; the backend enforces roles on every request. */
function menuFor(user: User | null): { title: string; views: View[] }[] {
  return [
    { title: 'Shop', views: SHOP },
    { title: 'More', views: MORE },
    { title: 'Manage', views: MANAGE.filter((v) => canOpen(v.id, user)) },
  ].filter((group) => group.views.length > 0)
}

/** On a phone the menu scrolls sideways; keep the current view in sight. */
function showInMenu(item: HTMLAnchorElement | null) {
  const nav = item?.closest('nav')
  if (item && nav) nav.scrollLeft = item.offsetLeft - nav.offsetLeft - (nav.clientWidth - item.offsetWidth) / 2
}

export default function App() {
  const route = useRoute()
  const tab = tabOf(route.view)
  const [user, setUser] = useState<User | null>(null)
  const [checked, setChecked] = useState(false)
  const [demo, setDemo] = useState(false)
  const [unread, setUnread] = useState(0)
  const [alertVersion, setAlertVersion] = useState(0)
  const [logoutError, setLogoutError] = useState<string | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    setSessionLostHandler(() => setUser(null))
    fetchSession(controller.signal)
      .then((session) => {
        setUser(session.user)
        setDemo(session.demo)
      })
      .catch(() => {}) // the start page reports an unreachable backend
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

  function loggedOut() {
    setUser(null)
    setUnread(0)
    goTo('home')
  }

  async function handleLogout() {
    setLogoutError(null)
    try {
      await logout()
      loggedOut()
    } catch (e) {
      setLogoutError((e as Error).message)
    }
  }

  const needsLogin = user === null && (tab === 'following' || tab === 'lists' || tab === 'alerts' || tab === 'account' || tab === 'login' || !canOpen(tab, null))

  function loggedInTo(loggedIn: User) {
    setUser(loggedIn)
    if (loggedIn.guest || tab === 'login') goTo('lists')
    else if (!canOpen(tab, loggedIn)) goTo('home')
  }

  const menuTab = tab === 'product' || tab === 'search' ? 'catalog' : tab
  const page = tab === 'account' ? ACCOUNT : [...SHOP, ...MORE, ...MANAGE].find((v) => v.id === menuTab)

  return (
    <div className="app">
      <div className="side">
        <a className="logo" href={hrefTo('home')}>
          <img src={logoOnDark} alt="NEXORA, start page" width="480" height="101" />
        </a>
        <nav aria-label="Views">
          {menuFor(user).map((group) => (
            <div key={group.title} className="menu-group">
              <p className="menu-title">{group.title}</p>
              {group.views.map((v) => (
                <a
                  key={v.id}
                  href={hrefTo(v.id)}
                  className={v.id === menuTab ? 'menu-item active' : 'menu-item'}
                  aria-current={v.id === menuTab ? 'page' : undefined}
                  ref={v.id === menuTab ? showInMenu : undefined}
                >
                  <Icon name={v.icon} />
                  {v.label}
                  {v.id === 'alerts' && user && unread > 0 && (
                    <span className="count" aria-label={`${unread} unread`}>
                      {unread}
                    </span>
                  )}
                </a>
              ))}
            </div>
          ))}
        </nav>
      </div>

      <div className="content">
        <header className="topbar">
          <p className="notice">
            {tab === 'mandi' ? (
              <>
                <strong className="badge real">Real data</strong> Official wholesale prices. Only this page has them; shop prices in NEXORA are samples.
              </>
            ) : (
              <>
                <strong className="badge sample">Sample data</strong>{' '}
                {user?.guest
                  ? 'Your private demo, deleted after a day. Shops, brands and shop prices are made up.'
                  : 'Shops, brands and shop prices are made up.'}
              </>
            )}
          </p>
          {checked && (
            <div className="account">
              {user ? (
                <>
                  <button type="button" className="profile" title="Your account" onClick={() => goTo('account')}>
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
                <button type="button" onClick={() => goTo('login')}>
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
        {page && page.about && tab !== 'product' && !needsLogin && (
          <div className="page-head">
            <h1>{page.label}</h1>
            <p>{page.about}</p>
          </div>
        )}

      {tab === 'home' && <HomeView user={user} demo={demo} onDemo={loggedInTo} />}
      {tab === 'catalog' && <CatalogView key={`c:${route.detail}`} category={route.detail} />}
      {tab === 'search' && <CatalogView key={`s:${route.detail}`} query={route.detail} />}
      {tab === 'product' && checked && (
        <ProductView key={route.detail} productId={Number(route.detail)} onAlertCreated={user ? alertsChanged : undefined} />
      )}
      {tab === 'listings' && <ListingsView />}
      {tab === 'mandi' && <MandiView chosen={route.detail} />}
      {user && tab === 'following' && <FollowedView key={user.id} />}
      {user && tab === 'lists' && <ListsView key={user.id} compareAtOnce={user.guest} />}
      {user && tab === 'alerts' && <AlertsView key={user.id} onChanged={alertsChanged} />}
      {user && tab === 'review' && <ReviewView />}
      {user && tab === 'import' && <ImportView key="admin" area="admin" />}
      {user && tab === 'feeds' && <ImportView key="partner" area="partner" />}
      {user && tab === 'sources' && <SourcesView />}
      {user && tab === 'categories' && <CategoriesView />}
      {user && tab === 'users' && <UsersView ownId={user.id} />}
      {user && tab === 'account' && <AccountView key={user.id} guest={user.guest} onRenamed={(displayName) => setUser({ ...user, displayName })} onDeleted={loggedOut} />}
      {user && tab === 'audit' && <AuditView />}
      {checked && needsLogin && (
        <AuthPanel
          demo={demo}
          onLogin={loggedInTo}
        />
      )}
      </div>
    </div>
  )
}
