import { useEffect, useState, type FormEvent } from 'react'
import { fetchUsers, updateUser, type Page, type Role, type UserAdmin } from './api'
import { LoadError } from './LoadError'

const EXTRA_ROLES: { role: Role; label: string }[] = [
  { role: 'PARTNER', label: 'Partner' },
  { role: 'REVIEWER', label: 'Reviewer' },
  { role: 'ADMIN', label: 'Administrator' },
]

/** Roles and account status. Changes apply to sessions that are already open. */
export function UsersView({ ownId }: { ownId: number }) {
  const [draft, setDraft] = useState('')
  const [query, setQuery] = useState('')
  const [page, setPage] = useState(0)
  const [users, setUsers] = useState<Page<UserAdmin> | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    fetchUsers({ query, page }, controller.signal)
      .then(setUsers)
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setError(e.message)
      })
    return () => controller.abort()
  }, [query, page])

  function search(e: FormEvent) {
    e.preventDefault()
    setPage(0)
    setQuery(draft)
  }

  async function change(user: UserAdmin, body: { roles?: Role[]; active?: boolean }) {
    setBusy(true)
    setError(null)
    try {
      const updated = await updateUser(user.id, body)
      setUsers((current) => current && { ...current, content: current.content.map((u) => (u.id === updated.id ? updated : u)) })
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <main className="results">
      <form className="filters" onSubmit={search}>
        <input aria-label="Search users" placeholder="Search by email or name" maxLength={100} value={draft} onChange={(e) => setDraft(e.target.value)} />
        <button type="submit">Search</button>
      </form>
      {error && <LoadError message={error} canRetry={users === null} />}
      {!users && !error && <p className="status">Loading…</p>}
      {users?.content.length === 0 && <p className="status">No users match.</p>}
      {users && users.content.length > 0 && (
        <>
          <table className="plain">
            <thead>
              <tr>
                <th>User</th>
                <th>Roles</th>
                <th>Account</th>
              </tr>
            </thead>
            <tbody>
              {users.content.map((u) => (
                <tr key={u.id}>
                  <td>
                    {u.displayName}
                    <div className="muted">{u.email}</div>
                  </td>
                  <td>
                    <div className="actions">
                      {EXTRA_ROLES.map(({ role, label }) => (
                        <label key={role}>
                          <input
                            type="checkbox"
                            aria-label={`${label}: ${u.email}`}
                            checked={u.roles.includes(role)}
                            disabled={busy || u.id === ownId}
                            onChange={(e) =>
                              change(u, { roles: e.target.checked ? [...u.roles, role] : u.roles.filter((r) => r !== role) })
                            }
                          />{' '}
                          {label}
                        </label>
                      ))}
                    </div>
                  </td>
                  <td>
                    {u.id === ownId ? (
                      <span className="muted">your account</span>
                    ) : (
                      <button
                        type="button"
                        className={u.active ? 'secondary' : undefined}
                        disabled={busy}
                        aria-label={`${u.active ? 'Disable' : 'Enable'} ${u.email}`}
                        onClick={() => change(u, { active: !u.active })}
                      >
                        {u.active ? 'Disable' : 'Enable'}
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <div className="pager">
            <button type="button" disabled={page === 0} onClick={() => setPage(page - 1)}>
              Previous
            </button>
            <span>
              Page {users.page + 1} of {users.totalPages} ({users.totalElements} users)
            </span>
            <button type="button" disabled={page + 1 >= users.totalPages} onClick={() => setPage(page + 1)}>
              Next
            </button>
          </div>
        </>
      )}
    </main>
  )
}
