// Types mirror the backend DTOs in com.nexora.catalog.api.CatalogDtos.
// Money arrives as a JSON number with two decimals; it is only formatted here, never computed.

export interface Category {
  id: number
  parentId: number | null
  name: string
  slug: string
}

export interface ProductSummary {
  id: number
  brand: string
  model: string
  title: string
  categorySlug: string
  status: string
  inStockOfferCount: number
  lowestPrice: number | null
  currency: string | null
}

export interface ProductDetail {
  id: number
  brand: string
  model: string
  title: string
  category: Category
  status: string
  attributes: { key: string; value: string }[]
  inStockOfferCount: number
  lowestPrice: number | null
  currency: string | null
}

export interface Listing {
  id: number
  storeId: number
  storeName: string
  storeRegion: string
  sourceName: string
  synthetic: boolean
  title: string
  url: string | null
  availability: string
  currency: string
  price: number
  shippingCost: number
  lastObservedAt: string
}

export interface Page<T> {
  content: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface SearchParams {
  query: string
  category: string
  brand: string
  page: number
}

/** Error carrying the backend's Problem Details message when one is available. */
export class ApiError extends Error {
  readonly status: number

  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

async function getJson<T>(path: string, signal?: AbortSignal): Promise<T> {
  let response: Response
  try {
    response = await fetch(path, { signal, headers: { Accept: 'application/json' } })
  } catch (e) {
    if (e instanceof DOMException && e.name === 'AbortError') throw e
    throw new ApiError(0, 'Cannot reach the NEXORA API. Is the backend running on port 8080?')
  }
  if (!response.ok) {
    let message = `Request failed (${response.status})`
    try {
      const problem = await response.json()
      if (problem?.detail) message = problem.detail
    } catch {
      // Body was not JSON; keep the generic message.
    }
    throw new ApiError(response.status, message)
  }
  return response.json() as Promise<T>
}

export const PAGE_SIZE = 10

export function fetchCategories(signal?: AbortSignal) {
  return getJson<Category[]>('/api/v1/categories', signal)
}

export function searchProducts(params: SearchParams, signal?: AbortSignal) {
  const qs = new URLSearchParams({ page: String(params.page), size: String(PAGE_SIZE) })
  if (params.query.trim()) qs.set('query', params.query.trim())
  if (params.category) qs.set('category', params.category)
  if (params.brand.trim()) qs.set('brand', params.brand.trim())
  return getJson<Page<ProductSummary>>(`/api/v1/products?${qs}`, signal)
}

export function fetchProduct(id: number, signal?: AbortSignal) {
  return getJson<ProductDetail>(`/api/v1/products/${id}`, signal)
}

export function fetchListings(id: number, signal?: AbortSignal) {
  return getJson<Listing[]>(`/api/v1/products/${id}/listings`, signal)
}

export function formatMoney(amount: number | null, currency: string | null): string {
  if (amount === null || currency === null) return '—'
  return new Intl.NumberFormat('en-IN', { style: 'currency', currency }).format(amount)
}
