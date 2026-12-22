import { useEffect, useState } from 'react'

/** The page is in the address after "#", so the back button works and a product can be shared: #product/12, #catalog/fruits. */
export interface Route {
  view: string
  /** What the view shows: a product id or a category. Empty when not given. */
  detail: string
}

function read(): Route {
  const [view = '', detail = ''] = window.location.hash.replace(/^#\/?/, '').split('/')
  return { view, detail: safeDecode(detail) }
}

/** The address can be typed by hand; a broken escape such as "%" must not stop the page. */
function safeDecode(text: string) {
  try {
    return decodeURIComponent(text)
  } catch {
    return text
  }
}

export function hrefTo(view: string, detail?: string | number) {
  return detail === undefined ? `#${view}` : `#${view}/${encodeURIComponent(detail)}`
}

export function goTo(view: string, detail?: string | number) {
  window.location.hash = hrefTo(view, detail)
}

export function useRoute(): Route {
  const [route, setRoute] = useState(read)
  useEffect(() => {
    const changed = () => {
      setRoute(read())
      window.scrollTo(0, 0)
    }
    window.addEventListener('hashchange', changed)
    return () => window.removeEventListener('hashchange', changed)
  }, [])
  return route
}
