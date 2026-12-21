import { useState } from 'react'
import { CatalogView } from './CatalogView'
import { ImportView } from './ImportView'
import { ListingsView } from './ListingsView'

const TABS = [
  { id: 'catalog', label: 'Catalog' },
  { id: 'listings', label: 'Listings' },
  { id: 'import', label: 'Import CSV' },
] as const
type Tab = (typeof TABS)[number]['id']

export default function App() {
  const [tab, setTab] = useState<Tab>('catalog')

  return (
    <div className="app">
      <header>
        <h1>NEXORA</h1>
        <p className="tagline">Price intelligence catalog</p>
      </header>

      <p className="notice">Demo data: all brands, stores and prices shown here are synthetic.</p>

      <nav className="tabs" aria-label="Views">
        {TABS.map((t) => (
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
      {tab === 'import' && <ImportView />}
    </div>
  )
}
