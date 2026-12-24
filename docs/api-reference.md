# API

Examples with requests and answers: [api-examples.md](api-examples.md).

| Method | Path | Purpose |
|---|---|---|
| GET | `/actuator/health` | Liveness/readiness (includes DB check) |
| GET | `/api/v1/auth/session` | Logged-in user or `null`; sets the CSRF cookie |
| POST | `/api/v1/auth/register`, `/login`, `/logout` | Create a USER account; start and end a session |
| POST | `/api/v1/auth/demo` | Start a private demo account and log in; only with `NEXORA_SHOWCASE=true` |
| GET | `/api/v1/home` | Start page: an example list with its cheapest order; counts, price drops, categories |
| GET | `/api/v1/mandi-prices?state=` | Real wholesale prices of the newest day: typical price per kg of every product, for India or one state |
| GET | `/api/v1/mandi-prices/markets?commodity=&state=&page=&size=` | The price at each market |
| GET | `/api/v1/mandi-prices/history?commodity=&state=&days=` | Typical price per day, newest first |
| GET | `/api/v1/categories` | Category list (flat, with `parentId`) |
| GET | `/api/v1/products?query=&category=&brand=&attribute=&storeId=&minPrice=&maxPrice=&availability=&freshness=&sort=&page=&size=` | Search with pagination (`size` 1–50). `attribute=net_weight_g:5000` can be repeated; `sort` is `NAME`, `PRICE_ASC` or `PRICE_DESC`. One offer must meet all offer filters; only in-stock offers count unless `availability` is given |
| GET | `/api/v1/product-attributes` | Common attribute values for the filter |
| GET | `/api/v1/products/{id}` | Product detail, identity attributes, lowest in-stock price |
| GET | `/api/v1/products/{id}/listings` | Matched seller offers, cheapest first, with freshness |
| GET | `/api/v1/products/{id}/price-history?from=&to=` | Price history of every matched offer, one series per seller |
| GET | `/api/v1/listings?query=&storeId=&productId=&matchStatus=&availability=&freshness=&minPrice=&maxPrice=&sort=&page=&size=` | All listings, matched or not |
| GET | `/api/v1/listings/{id}` | One listing with freshness |
| GET | `/api/v1/products/{id}/price-history.csv?from=&to=` | The same as a file for a spreadsheet |
| GET | `/api/v1/listings/{id}/price-history?from=&to=` | Observations (default last 90 days, max 366 days / 1,000 points), lowest, highest, change, drops |
| GET | `/api/v1/sources`, `/api/v1/stores` | Reference data for filters and imports |
| GET, PATCH | `/api/v1/me` | Own name and saved preferences; change the name |
| PUT | `/api/v1/me/preferences` | `{"maxStores":2,"excludeStale":true}`, used when an optimization request leaves them out |
| POST | `/api/v1/me/password` | Change the password; logs out every other session |
| GET | `/api/v1/me/export` | Everything stored about the caller as a JSON file |
| POST | `/api/v1/me/deletion` | `{"password":"..."}` deletes the own account for good; demo accounts send none; 409 with a role besides USER |
| POST | `/api/v1/admin/sources` | Register a source (`name`, `sourceType`, `termsReference`) |
| POST | `/api/v1/admin/ingestion-jobs` | Import a CSV (multipart `sourceId`, `file`); returns the finished job, or with `async=true` a queued one (202) |
| POST | `/api/v1/admin/ingestion-jobs` | JSON `{"sourceId":4}`: queue reading a source over the network (202) |
| POST | `/api/v1/admin/ingestion-jobs/{id}/cancel` | Take a waiting job out of the queue; 409 once it has started |
| POST | `/api/v1/admin/ingestion-jobs/{id}/retry` | Run a failed job again as a new job (stored file, or a new fetch); 409 if a retry cannot help |
| PUT | `/api/v1/admin/sources/{id}/owner` | `{"userId":4}` lets that partner upload to the source; `null` removes the partner |
| PATCH | `/api/v1/admin/sources/{id}` | Pause or resume imports: `{"status":"PAUSED"}` or `{"status":"ACTIVE"}` |
| GET | `/api/v1/admin/sources/health` | Per source: fresh, aging and stale listings, newest price, last import |
| GET | `/api/v1/admin/ingestion-jobs`, `/{id}`, `/{id}/errors` | Job history, status and row errors |
| GET | `/api/v1/admin/users?query=&role=&page=&size=` | Accounts with roles and status |
| PATCH | `/api/v1/admin/users/{id}` | `{"roles":["PARTNER"]}` or `{"active":false}`; 409 for your own account |
| GET | `/api/v1/partner/sources` | Sources assigned to the logged-in partner |
| POST | `/api/v1/partner/feeds` | Upload a CSV (multipart `sourceId`, `file`); queued (202) |
| GET | `/api/v1/partner/feeds`, `/{id}`, `/{id}/errors` | The partner's own feeds, status and row errors; 404 for anyone else's |
| GET | `/api/v1/admin/match-reviews?status=NEEDS_REVIEW` | Review queue with suggested product, score and reasons |
| POST | `/api/v1/admin/match-reviews/{listingId}/decision` | `{"action":"APPROVE","productId":1}`, `{"action":"REJECT"}`, or `REASSIGN` with a `productId` for a listing that is already decided |
| GET | `/api/v1/admin/alert-failures?limit=` | Alert checks that failed, with the reason and whether repeating them worked |
| POST | `/api/v1/admin/match-reviews/{listingId}/product` | Create the product a listing has no match for (`categoryId`, `brand`, `model`, `title`) |
| POST | `/api/v1/admin/categories` | Add a category (`name`, optional `parentId`) |
| PATCH | `/api/v1/admin/categories/{id}` | Rename it: `{"name":"Fresh fruit","version":0}`; 409 if it changed since that version; the slug stays |
| GET | `/api/v1/admin/audit-events?action=&entityType=&entityId=&page=&size=` | Who did what: review decisions, new sources, imports |
| GET, POST | `/api/v1/shopping-lists` | The logged-in user's lists; create `{"name":"Monthly order"}` |
| GET, PATCH, DELETE | `/api/v1/shopping-lists/{id}` | List with items (and lowest in-stock price); rename; delete |
| POST | `/api/v1/shopping-lists/{id}/items` | Add `{"productId":1,"quantity":2}` (canonical product, qty 1–99; 409 if already listed) |
| PATCH, DELETE | `/api/v1/shopping-lists/{id}/items/{itemId}` | Change quantity `{"quantity":3}`; remove |
| POST | `/api/v1/shopping-lists/{id}/optimization-runs` | Compute and store a run; optional `{"maxStores":1-5,"excludeStale":true}` |
| GET | `/api/v1/optimization-runs/{runId}` | Replay a stored run exactly as computed |
| GET | `/api/v1/followed-products` | Products the logged-in user follows, newest first |
| PUT, DELETE | `/api/v1/followed-products/{productId}` | Follow or unfollow; repeating either changes nothing |
| GET, POST | `/api/v1/price-alerts` | The logged-in user's alerts; create `{"productId":1,"conditionType":"PRICE_BELOW","threshold":20000}` or `PERCENT_DROP` |
| PATCH, DELETE | `/api/v1/price-alerts/{id}` | Change `threshold`, pause or resume with `active`; delete |
| GET | `/api/v1/price-alerts/deliveries`, `/deliveries/unread` | Notifications, newest first; unread count |
| POST | `/api/v1/price-alerts/deliveries/read` | Mark as read up to a notification: `{"upToId":7}` |
| GET | `/v3/api-docs`, `/swagger-ui.html` | OpenAPI 3 document and Swagger UI |
| GET | `/actuator/metrics/{name}` | Counts and durations, listed in [docs/api-examples.md](api-examples.md#metrics) |

Login, searches, imports, alerts and optimization runs are limited per minute (429 with `Retry-After`); the limits are in
`.env.example`.

CSV columns and rules: [docs/csv-format.md](csv-format.md). `/admin/match-reviews` needs REVIEWER or ADMIN, `/partner` needs PARTNER; every other `/admin` path and `/actuator/metrics` need ADMIN.

Errors use RFC 7807 Problem Details. Examples: [docs/api-examples.md](api-examples.md).
