import { useEffect, useState, type FormEvent } from 'react'
import { MY_DATA_URL, changePassword, deleteAccount, fetchProfile, renameAccount, savePreferences, type Preferences } from './api'

interface Props {
  guest: boolean
  onRenamed: (displayName: string) => void
  onDeleted: () => void
}

/** The user's own name, shopping preferences, password and data. */
export function AccountView({ guest, onRenamed, onDeleted }: Props) {
  const [email, setEmail] = useState<string | null>(null)
  const [name, setName] = useState('')
  const [preferences, setPreferences] = useState<Preferences>({ maxStores: 3, excludeStale: false })
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const [deleting, setDeleting] = useState(false)
  const [confirmation, setConfirmation] = useState('')
  const [busy, setBusy] = useState(false)
  const [done, setDone] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    fetchProfile(controller.signal)
      .then((profile) => {
        setEmail(profile.email)
        setName(profile.displayName)
        if (profile.preferences) setPreferences(profile.preferences)
      })
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setError(e.message)
      })
    return () => controller.abort()
  }, [])

  async function run(e: FormEvent, action: () => Promise<unknown>, message: string) {
    e.preventDefault()
    setBusy(true)
    setDone(null)
    setError(null)
    try {
      await action()
      setDone(message)
    } catch (err) {
      setError((err as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <main className="results">
      {done && <p role="status">{done}</p>}
      {error && (
        <p className="status error" role="alert">
          {error}
        </p>
      )}
      {!email && !error && <p className="status">Loading…</p>}
      {email && (
        <>
          <h3>Name</h3>
          <p className="muted">{guest ? 'Demo account without a password, deleted after a day.' : email}</p>
          <form className="filters" onSubmit={(e) => run(e, async () => onRenamed((await renameAccount(name)).displayName), 'Name saved.')}>
            <input aria-label="Name" required maxLength={120} value={name} onChange={(e) => setName(e.target.value)} />
            <button type="submit" disabled={busy}>
              Save name
            </button>
          </form>

          <h3>Shopping preferences</h3>
          <p className="muted">Used as the starting choice when you compare plans for a shopping list.</p>
          <form className="filters" onSubmit={(e) => run(e, () => savePreferences(preferences), 'Preferences saved.')}>
            <label>
              Max stores{' '}
              <select value={preferences.maxStores} onChange={(e) => setPreferences({ ...preferences, maxStores: Number(e.target.value) })}>
                {[1, 2, 3, 4, 5].map((n) => (
                  <option key={n} value={n}>
                    {n}
                  </option>
                ))}
              </select>
            </label>
            <label>
              <input type="checkbox" checked={preferences.excludeStale} onChange={(e) => setPreferences({ ...preferences, excludeStale: e.target.checked })} />{' '}
              Exclude stale prices
            </label>
            <button type="submit" disabled={busy}>
              Save preferences
            </button>
          </form>

          {!guest && (
            <>
              <h3>Password</h3>
              <p className="muted">Changing it logs you out everywhere else.</p>
              <form
                className="filters"
                onSubmit={(e) =>
                  run(
                    e,
                    async () => {
                      await changePassword(current, next)
                      setCurrent('')
                      setNext('')
                    },
                    'Password changed.',
                  )
                }
              >
                <input type="password" aria-label="Current password" placeholder="Current password" autoComplete="current-password" required value={current} onChange={(e) => setCurrent(e.target.value)} />
                <input type="password" aria-label="New password" placeholder="New password (8 or more characters)" autoComplete="new-password" required minLength={8} maxLength={72} value={next} onChange={(e) => setNext(e.target.value)} />
                <button type="submit" disabled={busy}>
                  Change password
                </button>
              </form>
            </>
          )}

          <h3>Your data</h3>
          <p className="muted">Your account, lists, comparisons, followed products, alerts and notifications in one JSON file.</p>
          <p>
            <a href={MY_DATA_URL} download>
              Download my data
            </a>
          </p>

          <h3>Delete account</h3>
          <p className="muted">Deletes your account, lists, followed products and alerts for good and logs you out everywhere.</p>
          {!deleting && (
            <button type="button" onClick={() => setDeleting(true)}>
              Delete my account…
            </button>
          )}
          {deleting && (
            <form
              className="filters"
              onSubmit={(e) =>
                run(
                  e,
                  async () => {
                    await deleteAccount(guest ? null : confirmation)
                    onDeleted()
                  },
                  'Account deleted.',
                )
              }
            >
              {!guest && (
                <input type="password" aria-label="Password to confirm" placeholder="Your password" autoComplete="current-password" required value={confirmation} onChange={(e) => setConfirmation(e.target.value)} />
              )}
              <button type="submit" disabled={busy}>
                Delete for good
              </button>
              <button type="button" disabled={busy} onClick={() => { setDeleting(false); setConfirmation('') }}>
                Keep my account
              </button>
            </form>
          )}
        </>
      )}
    </main>
  )
}
