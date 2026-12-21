// Types mirror the backend DTOs (catalog, pricing, ingestion and source APIs).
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
  freshness: Freshness
}

export type Freshness = 'FRESH' | 'AGING' | 'STALE'
export type MatchStatus = 'PENDING' | 'MATCHED' | 'NEEDS_REVIEW' | 'REJECTED'
export type Availability = 'IN_STOCK' | 'OUT_OF_STOCK' | 'DISCONTINUED'

/** Mirrors PricingService.ListingRowDto: any listing, matched or not. */
export interface ListingRow {
  id: number
  title: string
  brand: string | null
  model: string | null
  attributes: Record<string, string>
  storeId: number
  storeName: string
  storeRegion: string
  sourceName: string
  synthetic: boolean
  productId: number | null
  matchStatus: MatchStatus
  availability: Availability
  price: number
  shippingCost: number
  currency: string
  url: string | null
  lastObservedAt: string
  freshness: Freshness
}

export interface PriceChange {
  from: number
  to: number
  amount: number
  percent: number | null
}

export interface PriceHistory {
  listing: ListingRow
  from: string
  to: string
  points: { observedAt: string; price: number }[]
  summary: {
    observationCount: number
    lowest: number | null
    highest: number | null
    first: number | null
    latest: number | null
    change: PriceChange | null
    priceDrops: number
  }
}

export interface Store {
  id: number
  name: string
  region: string
  sourceId: number
  sourceName: string
  synthetic: boolean
}

export interface Source {
  id: number
  name: string
  sourceType: string
  status: string
  synthetic: boolean
}

export interface IngestionJob {
  id: number
  sourceId: number
  status: 'PENDING' | 'RUNNING' | 'COMPLETED' | 'PARTIALLY_FAILED' | 'FAILED'
  fileName: string | null
  startedAt: string
  completedAt: string | null
  recordsSeen: number
  recordsSucceeded: number
  recordsFailed: number
  recordsDuplicate: number
  listingsCreated: number
  observationsCreated: number
  failureReason: string | null
}

export interface IngestionError {
  rowNumber: number
  sourceRecordKey: string | null
  errorCode: string
  message: string
  retryable: boolean
}

export interface ListingFilters {
  query: string
  storeId: string
  matchStatus: string
  availability: string
  freshness: string
  minPrice: string
  maxPrice: string
  sort: string
  page: number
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

async function getJson<T>(path: string, signal?: AbortSignal, init?: RequestInit): Promise<T> {
  let response: Response
  try {
    response = await fetch(path, { ...init, signal, headers: { Accept: 'application/json' } })
  } catch (e) {
    if (e instanceof DOMException && e.name === 'AbortError') throw e
    throw new ApiError(0, 'Cannot reach the NEXORA API. Is the backend running (see NEXORA_API_URL)?')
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

export function searchListings(f: ListingFilters, signal?: AbortSignal) {
  const qs = new URLSearchParams({ page: String(f.page), size: String(PAGE_SIZE), sort: f.sort })
  for (const key of ['query', 'storeId', 'matchStatus', 'availability', 'freshness', 'minPrice', 'maxPrice'] as const) {
    const value = f[key].trim()
    if (value) qs.set(key, value)
  }
  return getJson<Page<ListingRow>>(`/api/v1/listings?${qs}`, signal)
}

export function fetchPriceHistory(listingId: number, signal?: AbortSignal) {
  return getJson<PriceHistory>(`/api/v1/listings/${listingId}/price-history`, signal)
}

export function fetchStores(signal?: AbortSignal) {
  return getJson<Store[]>('/api/v1/stores', signal)
}

export function fetchSources(signal?: AbortSignal) {
  return getJson<Source[]>('/api/v1/sources', signal)
}

export function fetchJobs(signal?: AbortSignal) {
  return getJson<Page<IngestionJob>>('/api/v1/admin/ingestion-jobs?size=10', signal)
}

export function fetchJobErrors(jobId: number, signal?: AbortSignal) {
  return getJson<Page<IngestionError>>(`/api/v1/admin/ingestion-jobs/${jobId}/errors?size=200`, signal)
}

export function uploadCsv(sourceId: number, file: File) {
  const body = new FormData()
  body.set('sourceId', String(sourceId))
  body.set('file', file)
  return getJson<IngestionJob>('/api/v1/admin/ingestion-jobs', undefined, { method: 'POST', body })
}

export function formatDateTime(iso: string): string {
  return new Date(iso).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' })
}

export function formatMoney(amount: number | null, currency: string | null): string {
  if (amount === null || currency === null) return '—'
  return new Intl.NumberFormat('en-IN', { style: 'currency', currency }).format(amount)
}
