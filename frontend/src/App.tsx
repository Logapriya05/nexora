import { useEffect, useState } from 'react'
import { fetchSession, logout, setSessionLostHandler, type User } from './api'
import { AuthPanel } from './AuthPanel'
import { CatalogView } from './CatalogView'
import { ImportView } from './ImportView'
import { ListingsView } from './ListingsView'
import { ListsView } from './ListsView'

type Tab = 'catalog' | 'listings' | 'lists' | 'import' | 'login'

/** Only what is worth showing; the backend enforces roles on every request. */
function tabsFor(user: User | null): { id: Tab; label: string }[] {
  return [
    { id: 'catalog', label: 'Catalog' },
    { id: 'listings', label: 'Listings' },
    { id: 'lists', label: 'Shopping lists' },
    ...(user?.roles.includes('ADMIN') ? [{ id: 'import' as const, label: 'Import CSV' }] : []),
  ]
}

export default function App() {
  const [tab, setTab] = useState<Tab>('catalog')
  const [user, setUser] = useState<User | null>(null)
  const [checked, setChecked] = useState(false)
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

  async function handleLogout() {
    setLogoutError(null)
    try {
      await logout()
      setUser(null)
      setTab('catalog')
    } catch (e) {
      setLogoutError((e as Error).message)
    }
  }

  const needsLogin = user === null && (tab === 'lists' || tab === 'import' || tab === 'login')

  return (
    <div className="app">
      <header>
        <h1>NEXORA</h1>
        <p className="tagline">Price intelligence and shopping optimization</p>
        {checked && (
          <div className="account">
            {user ? (
              <>
                <span>{user.displayName}</span>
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
          </button>
        ))}
      </nav>

      {tab === 'catalog' && <CatalogView />}
      {tab === 'listings' && <ListingsView />}
      {user && tab === 'lists' && <ListsView key={user.id} />}
      {user && tab === 'import' && <ImportView />}
      {checked && needsLogin && (
        <AuthPanel
          onLogin={(loggedIn) => {
            setUser(loggedIn)
            if (tab === 'login') setTab('lists')
            if (tab === 'import' && !loggedIn.roles.includes('ADMIN')) setTab('catalog')
          }}
        />
      )}
    </div>
  )
}
