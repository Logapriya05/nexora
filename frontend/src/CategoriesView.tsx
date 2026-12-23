import { useEffect, useState, type FormEvent } from 'react'
import { createCategory, fetchCategories, renameCategory, type Category } from './api'
import { LoadError } from './LoadError'

/** Parents before children, with the depth for indentation. */
function inTreeOrder(all: Category[], parentId: number | null = null, depth = 0): { category: Category; depth: number }[] {
  return all
    .filter((c) => c.parentId === parentId)
    .flatMap((category) => [{ category, depth }, ...inTreeOrder(all, category.id, depth + 1)])
}

export function CategoriesView() {
  const [categories, setCategories] = useState<Category[] | null>(null)
  const [version, setVersion] = useState(0)
  const [name, setName] = useState('')
  const [parent, setParent] = useState('')
  const [editing, setEditing] = useState<{ id: number; name: string; version: number } | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    fetchCategories(controller.signal)
      .then(setCategories)
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setError(e.message)
      })
    return () => controller.abort()
  }, [version])

  async function run(e: FormEvent, action: () => Promise<unknown>, onDone: () => void) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await action()
      onDone()
    } catch (err) {
      setError((err as Error).message)
    } finally {
      setBusy(false)
      setVersion((v) => v + 1) // also after a refusal, which often means that somebody else changed something
    }
  }

  return (
    <main className="results">
      <form className="filters" onSubmit={(e) => run(e, () => createCategory(name, parent ? Number(parent) : null), () => setName(''))}>
        <input aria-label="New category" placeholder="New category" required maxLength={120} value={name} onChange={(e) => setName(e.target.value)} />
        <select aria-label="Inside" value={parent} onChange={(e) => setParent(e.target.value)}>
          <option value="">Top level</option>
          {categories?.map((c) => (
            <option key={c.id} value={c.id}>
              Inside {c.name}
            </option>
          ))}
        </select>
        <button type="submit" disabled={busy}>
          Add
        </button>
      </form>
      {error && <LoadError message={error} canRetry={categories === null} />}
      {!categories && !error && <p className="status">Loading…</p>}
      {categories && (
        <table className="plain">
          <thead>
            <tr>
              <th>Category</th>
              <th>Address name</th>
              <th />
            </tr>
          </thead>
          <tbody>
            {inTreeOrder(categories).map(({ category: c, depth }) => (
              <tr key={c.id}>
                <td style={{ paddingLeft: `${0.5 + depth * 1.5}rem` }}>
                  {editing?.id === c.id ? (
                    <form className="filters" onSubmit={(e) => run(e, () => renameCategory(c.id, editing.name, editing.version), () => setEditing(null))}>
                      <input aria-label={`New name for ${c.name}`} required maxLength={120} value={editing.name} onChange={(e) => setEditing({ ...editing, name: e.target.value })} />
                      <button type="submit" disabled={busy}>
                        Save
                      </button>
                      <button type="button" className="secondary" onClick={() => setEditing(null)}>
                        Cancel
                      </button>
                    </form>
                  ) : (
                    c.name
                  )}
                </td>
                <td className="muted">{c.slug}</td>
                <td>
                  {editing?.id !== c.id && (
                    <button type="button" className="link" aria-label={`Rename ${c.name}`} onClick={() => setEditing({ id: c.id, name: c.name, version: c.version })}>
                      Rename
                    </button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </main>
  )
}
