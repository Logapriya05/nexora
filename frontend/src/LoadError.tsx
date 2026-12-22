/** Something the page needs could not be loaded. Loading the page again is safe: the address says what it shows. */
export function LoadError({ message, canRetry = true }: { message: string; canRetry?: boolean }) {
  return (
    <div className="status error" role="alert">
      <p>{message}</p>
      {canRetry && (
        <button type="button" className="secondary" onClick={() => window.location.reload()}>
          Try again
        </button>
      )}
    </div>
  )
}
