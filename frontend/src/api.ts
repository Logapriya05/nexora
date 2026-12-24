// Types mirror the backend DTOs (catalog, pricing, ingestion and source APIs).
// Money arrives as a JSON number with two decimals; it is only formatted here, never computed.

export interface Category {
  id: number
  parentId: number | null
  name: string
  slug: string
  /** Sent back with a change, so that nobody overwrites a newer one unseen. */
  version: number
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
  highestPrice: number | null
  currency: string | null
  /** Size and colour as text, e.g. "256 GB, black"; may be empty. */
  variant: string
  imageKey: string | null
  unitPrice: UnitPrice | null
}

/** What one kg, litre or piece costs at the lowest price. */
export interface UnitPrice {
  amount: number
  unit: string
}

export interface ProductDetail {
  id: number
  brand: string
  model: string
  title: string
  category: Category
  status: string
  attributes: Attribute[]
  inStockOfferCount: number
  lowestPrice: number | null
  highestPrice: number | null
  currency: string | null
  variant: string
  imageKey: string | null
  unitPrice: UnitPrice | null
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
  /** FETCH jobs read the source over the network; FILE jobs an uploaded file. */
  kind: 'FILE' | 'FETCH'
  status: 'PENDING' | 'RUNNING' | 'COMPLETED' | 'PARTIALLY_FAILED' | 'FAILED' | 'CANCELLED'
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
  retryOfJobId: number | null
  attempt: number
  retryable: boolean
}

/** freshness is that of the newest price; null when the source has no listings. */
export interface SourceHealth extends Source {
  fetchable: boolean
  /** The partner who uploads this source's feeds. */
  ownerId: number | null
  ownerEmail: string | null
  listings: number
  fresh: number
  aging: number
  stale: number
  lastObservedAt: string | null
  freshness: Freshness | null
  lastJobId: number | null
  lastJobStatus: IngestionJob['status'] | null
  lastJobStartedAt: string | null
}

export interface IngestionError {
  rowNumber: number
  sourceRecordKey: string | null
  errorCode: string
  message: string
  retryable: boolean
  attemptCount: number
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
  /** key:value, or empty */
  attribute: string
  storeId: string
  minPrice: string
  maxPrice: string
  availability: string
  freshness: string
  sort: string
  page: number
}

export const EMPTY_SEARCH: SearchParams = {
  query: '',
  category: '',
  brand: '',
  attribute: '',
  storeId: '',
  minPrice: '',
  maxPrice: '',
  availability: '',
  freshness: '',
  sort: 'NAME',
  page: 0,
}

/** Error carrying the backend's Problem Details message when one is available. */
export class ApiError extends Error {
  readonly status: number

  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

/** Called when the server says the session is gone (expired, logged out elsewhere, account disabled). */
let onSessionLost: () => void = () => {}
export function setSessionLostHandler(handler: () => void) {
  onSessionLost = handler
}

/** The backend refuses state-changing requests unless its XSRF-TOKEN cookie is repeated in this header. */
function csrfHeader(method: string | undefined): Record<string, string> {
  const token = document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]*)/)?.[1]
  return method && method !== 'GET' && token ? { 'X-XSRF-TOKEN': decodeURIComponent(token) } : {}
}

async function getJson<T>(path: string, signal?: AbortSignal, init?: RequestInit): Promise<T> {
  let response: Response
  try {
    response = await fetch(path, {
      ...init,
      signal,
      headers: { Accept: 'application/json', ...csrfHeader(init?.method), ...init?.headers },
    })
  } catch (e) {
    if (e instanceof DOMException && e.name === 'AbortError') throw e
    throw new ApiError(0, 'Cannot reach the NEXORA API. Is the backend running (see NEXORA_API_URL)?')
  }
  if (!response.ok) {
    let message = `Request failed (${response.status})`
    try {
      const problem = await response.json()
      if (problem?.detail) message = problem.detail
      // Validation problems list each field, e.g. "quantity: must be less than or equal to 99".
      if (Array.isArray(problem?.errors) && problem.errors.length > 0) message += ': ' + problem.errors.join('; ')
    } catch {
      // Body was not JSON; keep the generic message.
    }
    if (response.status === 401 && path !== LOGIN_PATH) onSessionLost()
    throw new ApiError(response.status, message)
  }
  if (response.status === 204) return undefined as T
  return response.json() as Promise<T>
}

function sendJson<T>(method: 'POST' | 'PUT' | 'PATCH' | 'DELETE', path: string, body?: unknown): Promise<T> {
  return getJson<T>(path, undefined, {
    method,
    headers: body === undefined ? undefined : { 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
}

// ------------------------------------------------------------ authentication

export type Role = 'USER' | 'PARTNER' | 'REVIEWER' | 'ADMIN'

export interface User {
  id: number
  email: string
  displayName: string
  roles: Role[]
  /** A demo account without a password, deleted after a day. */
  guest: boolean
}

const LOGIN_PATH = '/api/v1/auth/login'

/** user is null for a visitor; demo: a demo account can be started. Also makes the backend set the CSRF cookie. */
export function fetchSession(signal?: AbortSignal) {
  return getJson<{ user: User | null; demo: boolean }>('/api/v1/auth/session', signal)
}

/** Logs in to a new private demo account. */
export function startDemo() {
  return sendJson<User>('POST', '/api/v1/auth/demo')
}

export function login(email: string, password: string) {
  return sendJson<User>('POST', LOGIN_PATH, { email, password })
}

export function register(email: string, displayName: string, password: string) {
  return sendJson<User>('POST', '/api/v1/auth/register', { email, displayName, password })
}

/** Logging out deletes the CSRF cookie, so ask for a new one in case the next step is another login. */
export async function logout(): Promise<void> {
  await sendJson<void>('POST', '/api/v1/auth/logout')
  await fetchSession()
}

export const PAGE_SIZE = 10

export function fetchCategories(signal?: AbortSignal) {
  return getJson<Category[]>('/api/v1/categories', signal)
}

export interface Attribute {
  key: string
  value: string
}

export function fetchAttributes(signal?: AbortSignal) {
  return getJson<Attribute[]>('/api/v1/product-attributes', signal)
}

export function searchProducts(params: SearchParams, signal?: AbortSignal, size = PAGE_SIZE) {
  const { page, sort, ...filters } = params
  const qs = new URLSearchParams({ page: String(page), size: String(size), sort })
  for (const [key, value] of Object.entries(filters)) {
    if (value.trim()) qs.set(key, value.trim())
  }
  return getJson<Page<ProductSummary>>(`/api/v1/products?${qs}`, signal)
}

export function fetchProduct(id: number, signal?: AbortSignal) {
  return getJson<ProductDetail>(`/api/v1/products/${id}`, signal)
}

export interface ProductHistory {
  productId: number
  from: string
  to: string
  sellers: Pick<PriceHistory, 'listing' | 'points' | 'summary'>[]
}

export function fetchProductHistory(id: number, days: number, signal?: AbortSignal) {
  const from = new Date(Date.now() - days * 24 * 60 * 60 * 1000).toISOString()
  return getJson<ProductHistory>(`/api/v1/products/${id}/price-history?from=${from}`, signal)
}

/** The same prices as a file for a spreadsheet. */
export function productHistoryFileUrl(history: ProductHistory) {
  return `/api/v1/products/${history.productId}/price-history.csv?${new URLSearchParams({ from: history.from, to: history.to })}`
}

/** Today's lowest price compared with the last 60 days. The prices are null without enough history. */
export interface BuyingAdvice {
  verdict: 'BUY_NOW' | 'WAIT' | 'USUAL_PRICE' | 'NOT_ENOUGH_HISTORY' | 'NO_CURRENT_PRICE'
  usualPrice: number | null
  percentFromUsual: number | null
  lowest: number | null
  /** A day without a time, e.g. "2026-12-03". */
  lowestOn: string | null
  daysCompared: number
  cheaperDays: number
}

export function fetchBuyingAdvice(id: number, signal?: AbortSignal) {
  return getJson<BuyingAdvice>(`/api/v1/products/${id}/buying-advice`, signal)
}

// --------------------------------------------------------------- start page

/** A product's cheapest offer, compared with the same store's average of the last 30 days. */
export interface PriceDrop {
  productId: number
  brand: string
  model: string
  imageKey: string | null
  storeName: string
  price: number
  averagePrice: number
  percentBelow: number
  currency: string
}

export interface Home {
  stats: { products: number; stores: number; pricePoints: number; lastUpdated: string | null }
  priceDrops: PriceDrop[]
  categories: { slug: string; name: string; products: number; imageKey: string | null }[]
}

export function fetchHome(signal?: AbortSignal) {
  return getJson<Home>('/api/v1/home', signal)
}

// ------------------------------------------------------------- mandi prices

/** Real wholesale prices from data.gov.in, in rupees per kilogram. */
export interface MandiCommodity {
  name: string
  /** The middle price of all markets. */
  pricePerKg: number
  previousPricePerKg: number | null
  markets: number
}

export interface MandiOverview {
  enabled: boolean
  priceDate: string | null
  lastFetch: { finishedAt: string; received: number; saved: number; rejected: number } | null
  states: string[]
  commodities: MandiCommodity[]
}

export interface MandiMarketPrice {
  market: string
  district: string
  state: string
  variety: string
  grade: string
  lowestPerKg: number
  highestPerKg: number
  usualPerKg: number
}

export interface MandiDay {
  date: string
  pricePerKg: number
  markets: number
}

export function fetchMandiOverview(state: string, signal?: AbortSignal) {
  return getJson<MandiOverview>(`/api/v1/mandi-prices?${new URLSearchParams({ state })}`, signal)
}

export function fetchMandiMarkets(commodity: string, state: string, page: number, signal?: AbortSignal) {
  const qs = new URLSearchParams({ commodity, state, page: String(page), size: String(PAGE_SIZE) })
  return getJson<Page<MandiMarketPrice>>(`/api/v1/mandi-prices/markets?${qs}`, signal)
}

export function fetchMandiHistory(commodity: string, state: string, days: number, signal?: AbortSignal) {
  const qs = new URLSearchParams({ commodity, state, days: String(days) })
  return getJson<MandiDay[]>(`/api/v1/mandi-prices/history?${qs}`, signal)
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

export function fetchPriceHistory(listingId: number, days: number, signal?: AbortSignal) {
  const from = new Date(Date.now() - days * 24 * 60 * 60 * 1000).toISOString()
  return getJson<PriceHistory>(`/api/v1/listings/${listingId}/price-history?from=${from}`, signal)
}

export function fetchStores(signal?: AbortSignal) {
  return getJson<Store[]>('/api/v1/stores', signal)
}

/** Administrators import into any source; partners only see their own sources and feeds. */
export type ImportArea = 'admin' | 'partner'

const jobsPath = (area: ImportArea) => (area === 'admin' ? '/api/v1/admin/ingestion-jobs' : '/api/v1/partner/feeds')

export function fetchImportSources(area: ImportArea, signal?: AbortSignal) {
  return getJson<Pick<Source, 'id' | 'name' | 'status'>[]>(area === 'admin' ? '/api/v1/sources' : '/api/v1/partner/sources', signal)
}

export function fetchJobs(area: ImportArea, signal?: AbortSignal) {
  return getJson<Page<IngestionJob>>(`${jobsPath(area)}?size=10`, signal)
}

export function fetchJobErrors(area: ImportArea, jobId: number, signal?: AbortSignal) {
  return getJson<Page<IngestionError>>(`${jobsPath(area)}/${jobId}/errors?size=200`, signal)
}

export function isUnfinished(job: { status: IngestionJob['status'] }) {
  return job.status === 'PENDING' || job.status === 'RUNNING'
}

/** Queues reading a source over the network. */
export function fetchFromSource(sourceId: number) {
  return sendJson<IngestionJob>('POST', '/api/v1/admin/ingestion-jobs', { sourceId })
}

/** Queues the import; the returned job is still PENDING. */
export function uploadCsv(area: ImportArea, sourceId: number, file: File) {
  const body = new FormData()
  body.set('sourceId', String(sourceId))
  body.set('file', file)
  if (area === 'admin') body.set('async', 'true')
  return getJson<IngestionJob>(jobsPath(area), undefined, { method: 'POST', body })
}

/** Only a job that is still waiting; 409 once the worker has started it. */
export function cancelJob(jobId: number) {
  return sendJson<IngestionJob>('POST', `/api/v1/admin/ingestion-jobs/${jobId}/cancel`)
}

export function retryJob(jobId: number) {
  return sendJson<IngestionJob>('POST', `/api/v1/admin/ingestion-jobs/${jobId}/retry?async=true`)
}

export function fetchSourceHealth(signal?: AbortSignal) {
  return getJson<SourceHealth[]>('/api/v1/admin/sources/health', signal)
}

export function setSourceStatus(sourceId: number, status: 'ACTIVE' | 'PAUSED') {
  return sendJson<Source>('PATCH', `/api/v1/admin/sources/${sourceId}`, { status })
}

export function createProductFromListing(listingId: number, product: { categoryId: number; brand: string; model: string; title: string }) {
  return sendJson<{ productId: number; listingsMatched: number }>('POST', `/api/v1/admin/match-reviews/${listingId}/product`, product)
}

export function createCategory(name: string, parentId: number | null) {
  return sendJson<Category>('POST', '/api/v1/admin/categories', { name, parentId })
}

export function renameCategory(id: number, name: string, version: number) {
  return sendJson<Category>('PATCH', `/api/v1/admin/categories/${id}`, { name, version })
}

export const SOURCE_TYPES = ['CSV', 'PARTNER_FEED', 'PUBLIC_API', 'MOCK'] as const

export function createSource(name: string, sourceType: string, termsReference: string) {
  return sendJson<Source>('POST', '/api/v1/admin/sources', { name, sourceType, termsReference: termsReference || null })
}

export function setSourceOwner(sourceId: number, userId: number | null) {
  return sendJson<Source>('PUT', `/api/v1/admin/sources/${sourceId}/owner`, { userId })
}

// ---------------------------------------------------------------- own account

export interface Preferences {
  maxStores: number
  excludeStale: boolean
}

export interface Profile {
  email: string
  displayName: string
  /** null until the user saves some. */
  preferences: Preferences | null
}

export function fetchProfile(signal?: AbortSignal) {
  return getJson<Profile>('/api/v1/me', signal)
}

export function renameAccount(displayName: string) {
  return sendJson<Profile>('PATCH', '/api/v1/me', { displayName })
}

export function savePreferences(preferences: Preferences) {
  return sendJson<Preferences>('PUT', '/api/v1/me/preferences', preferences)
}

export function changePassword(currentPassword: string, newPassword: string) {
  return sendJson<void>('POST', '/api/v1/me/password', { currentPassword, newPassword })
}

/** A download of everything stored about the user, as JSON. */
export const MY_DATA_URL = '/api/v1/me/export'

/** For good. A demo account has no password to send. */
export async function deleteAccount(password: string | null): Promise<void> {
  await sendJson<void>('POST', '/api/v1/me/deletion', { password })
  await fetchSession()
}

// ---------------------------------------------------------------------- users

export interface UserAdmin {
  id: number
  email: string
  displayName: string
  active: boolean
  roles: Role[]
  createdAt: string
}

export function fetchUsers(params: { query?: string; role?: Role; page: number }, signal?: AbortSignal) {
  const qs = new URLSearchParams({ page: String(params.page), size: '20' })
  if (params.query?.trim()) qs.set('query', params.query.trim())
  if (params.role) qs.set('role', params.role)
  return getJson<Page<UserAdmin>>(`/api/v1/admin/users?${qs}`, signal)
}

export function updateUser(id: number, change: { roles?: Role[]; active?: boolean }) {
  return sendJson<UserAdmin>('PATCH', `/api/v1/admin/users/${id}`, change)
}

// ------------------------------------------------------- review queue and audit

export interface ReviewItem {
  listingId: number
  title: string
  brand: string | null
  model: string | null
  /** 14 digits, or null if the store sends none. */
  barcode: string | null
  attributes: Record<string, string>
  storeName: string
  sourceName: string
  synthetic: boolean
  price: number
  currency: string
  matchStatus: MatchStatus
  suggestedProductId: number | null
  suggestedProductTitle: string | null
  score: number | null
  reasons: string | null
  decidedAt: string | null
}

export interface AuditEvent {
  id: number
  createdAt: string
  actorId: number
  actorEmail: string
  action: string
  entityType: string
  entityId: number
  metadata: Record<string, unknown>
}

export function fetchReviews(status: MatchStatus, page: number, signal?: AbortSignal) {
  return getJson<Page<ReviewItem>>(`/api/v1/admin/match-reviews?status=${status}&page=${page}&size=${PAGE_SIZE}`, signal)
}

export function decideReview(listingId: number, action: 'APPROVE' | 'REJECT' | 'REASSIGN', productId: number | null, note: string) {
  return sendJson<unknown>('POST', `/api/v1/admin/match-reviews/${listingId}/decision`, { action, productId, note })
}

export function fetchAuditEvents(action: string, page: number, signal?: AbortSignal) {
  const qs = new URLSearchParams({ page: String(page), size: '20' })
  if (action) qs.set('action', action)
  return getJson<Page<AuditEvent>>(`/api/v1/admin/audit-events?${qs}`, signal)
}

// --------------------------------------------------------------- price alerts

export type AlertCondition = 'PRICE_BELOW' | 'PERCENT_DROP'

/** baselinePrice is the best price a PERCENT_DROP is measured from; targetPrice is what triggers the alert. */
export interface PriceAlert {
  id: number
  productId: number
  productTitle: string
  conditionType: AlertCondition
  threshold: number
  baselinePrice: number | null
  targetPrice: number
  currency: string
  active: boolean
  triggered: boolean
  createdAt: string
}

export interface AlertDelivery {
  id: number
  alertId: number
  productId: number
  productTitle: string
  price: number
  targetPrice: number
  currency: string
  listingId: number
  storeName: string
  observedAt: string
  deliveredAt: string
  read: boolean
}

export function fetchAlerts(signal?: AbortSignal) {
  return getJson<PriceAlert[]>('/api/v1/price-alerts', signal)
}

export function createAlert(productId: number, conditionType: AlertCondition, threshold: number) {
  return sendJson<PriceAlert>('POST', '/api/v1/price-alerts', { productId, conditionType, threshold })
}

export function updateAlert(id: number, change: { threshold?: number; active?: boolean }) {
  return sendJson<PriceAlert>('PATCH', `/api/v1/price-alerts/${id}`, change)
}

export function deleteAlert(id: number) {
  return sendJson<void>('DELETE', `/api/v1/price-alerts/${id}`)
}

export function fetchDeliveries(page: number, signal?: AbortSignal) {
  return getJson<Page<AlertDelivery>>(`/api/v1/price-alerts/deliveries?page=${page}&size=${PAGE_SIZE}`, signal)
}

export async function fetchUnreadCount(signal?: AbortSignal): Promise<number> {
  return (await getJson<{ unread: number }>('/api/v1/price-alerts/deliveries/unread', signal)).unread
}

/** Marks everything up to and including this delivery, so one that arrives meanwhile stays unread. */
export function markDeliveriesRead(upToId: number) {
  return sendJson<void>('POST', '/api/v1/price-alerts/deliveries/read', { upToId })
}

// ---------------------------------------------------------- followed products

export interface FollowedProduct {
  productId: number
  brand: string
  model: string
  title: string
  status: string
  inStockOfferCount: number
  lowestPrice: number | null
  currency: string | null
  activeAlerts: number
  followedAt: string
  imageKey: string | null
}

export function fetchFollowed(signal?: AbortSignal) {
  return getJson<FollowedProduct[]>('/api/v1/followed-products', signal)
}

export function setFollowed(productId: number, followed: boolean) {
  return sendJson<void>(followed ? 'PUT' : 'DELETE', `/api/v1/followed-products/${productId}`)
}

// ------------------------------------------------------------ shopping lists

export interface ListSummary {
  id: number
  name: string
  itemCount: number
  createdAt: string
  updatedAt: string
}

export interface ListItem {
  id: number
  productId: number
  brand: string
  model: string
  title: string
  productStatus: string
  quantity: number
  inStockOfferCount: number
  lowestPrice: number | null
  currency: string | null
  imageKey: string | null
}

export interface ListDetail {
  id: number
  name: string
  createdAt: string
  updatedAt: string
  items: ListItem[]
}

export function fetchLists(signal?: AbortSignal) {
  return getJson<ListSummary[]>('/api/v1/shopping-lists', signal)
}

export function fetchList(id: number, signal?: AbortSignal) {
  return getJson<ListDetail>(`/api/v1/shopping-lists/${id}`, signal)
}

export function createList(name: string) {
  return sendJson<ListDetail>('POST', '/api/v1/shopping-lists', { name })
}

export function deleteList(id: number) {
  return sendJson<void>('DELETE', `/api/v1/shopping-lists/${id}`)
}

export function addListItem(listId: number, productId: number, quantity: number) {
  return sendJson<ListDetail>('POST', `/api/v1/shopping-lists/${listId}/items`, { productId, quantity })
}

export function updateListItem(listId: number, itemId: number, quantity: number) {
  return sendJson<ListDetail>('PATCH', `/api/v1/shopping-lists/${listId}/items/${itemId}`, { quantity })
}

export function removeListItem(listId: number, itemId: number) {
  return sendJson<ListDetail>('DELETE', `/api/v1/shopping-lists/${listId}/items/${itemId}`)
}

// --------------------------------------------------------------- optimization

export type PlanType = 'BASELINE' | 'SINGLE_STORE' | 'MULTI_STORE'

export interface PlanLine {
  productId: number
  productName: string
  quantity: number
  listingId: number
  listingTitle: string
  unitPrice: number
  unitShipping: number
  lineItemCost: number
  freshness: Freshness
  observedAt: string
  synthetic: boolean
}

export interface PlanOrder {
  storeId: number
  storeName: string
  lines: PlanLine[]
  itemSubtotal: number
  itemShipping: number
  deliveryFee: number
  orderFee: number
  discount: number
  couponCode: string | null
  total: number
  meetsMinimum: boolean
  notes: string[]
}

export interface Plan {
  type: PlanType
  status: 'FEASIBLE' | 'INFEASIBLE' | 'SKIPPED'
  total: number | null
  storeCount: number
  orders: PlanOrder[]
  explanation: string[]
}

export interface StoreCandidate {
  storeId: number
  storeName: string
  status: 'FEASIBLE' | 'MISSING_ITEMS' | 'BELOW_MINIMUM'
  total: number | null
  missingProducts: string[]
}

export interface OptimizationRun {
  runId: number
  listId: number
  listName: string
  status: 'COMPLETED' | 'INFEASIBLE'
  algorithmVersion: string
  createdAt: string
  durationMs: number
  currency: string
  recommendedPlan: PlanType | null
  recommendedTotal: number | null
  summary: string[]
  warnings: string[]
  assumptions: string[]
  constraints: { maxStores: number; excludeStale: boolean; maxCombinations: number }
  baseline: Plan
  singleStore: Plan
  multiStore: Plan
  storeCandidates: StoreCandidate[]
  unavailableItems: string[]
  stats: {
    offersConsidered: number
    outOfStockExcluded: number
    otherCurrencyExcluded: number
    staleExcluded: number
    combinationsEvaluated: number
  }
}

export function runOptimization(listId: number, maxStores: number, excludeStale: boolean) {
  return sendJson<OptimizationRun>('POST', `/api/v1/shopping-lists/${listId}/optimization-runs`, {
    maxStores,
    excludeStale,
  })
}

export function formatDateTime(iso: string): string {
  return new Date(iso).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' })
}

export function formatDate(iso: string): string {
  return new Date(iso).toLocaleDateString('en-IN', { dateStyle: 'medium' })
}

export function formatMoney(amount: number | null, currency: string | null): string {
  if (amount === null || currency === null) return '—'
  return new Intl.NumberFormat('en-IN', { style: 'currency', currency, trailingZeroDisplay: 'stripIfInteger' }).format(amount)
}
