// Walks through the main journey over HTTP against a running NEXORA with the demo data:
// import -> import again -> review -> price history -> shopping list -> comparison.
//
//   NEXORA_DEMO_PASSWORD=... NEXORA_REVIEWER_PASSWORD=... NEXORA_ADMIN_PASSWORD=... node scripts/smoke-test.mjs http://localhost:8080
//
// Needs Node.js 20 or newer and nothing else. It can be repeated. It leaves the sample import and one review decision
// in the database, and deletes its shopping list.
import { readFile } from 'node:fs/promises'

const base = (process.argv[2] ?? 'http://localhost:8080').replace(/\/$/, '')
const passwords = {
  'demo@nexora.local': process.env.NEXORA_DEMO_PASSWORD,
  'reviewer@nexora.local': process.env.NEXORA_REVIEWER_PASSWORD,
  'admin@nexora.local': process.env.NEXORA_ADMIN_PASSWORD,
}
if (Object.values(passwords).some((password) => !password)) {
  console.error('Set NEXORA_DEMO_PASSWORD, NEXORA_REVIEWER_PASSWORD and NEXORA_ADMIN_PASSWORD to the passwords of these accounts.')
  process.exit(2)
}

let step = 0
function check(what, ok, seen) {
  if (!ok) throw new Error(`${what}: unexpected ${JSON.stringify(seen)}`)
  console.log(`ok ${++step} ${what}`)
}

/** One browser-like visitor: keeps cookies and repeats the CSRF cookie as a header. */
function visitor() {
  const cookies = new Map()
  return async function call(method, path, body) {
    const headers = { cookie: [...cookies].map(([k, v]) => `${k}=${v}`).join('; ') }
    if (cookies.has('XSRF-TOKEN')) headers['X-XSRF-TOKEN'] = cookies.get('XSRF-TOKEN')
    if (body && !(body instanceof FormData)) {
      headers['content-type'] = 'application/json'
      body = JSON.stringify(body)
    }
    const response = await fetch(base + path, { method, headers, body })
    for (const cookie of response.headers.getSetCookie()) {
      const [, name, value] = /^([^=]+)=([^;]*)/.exec(cookie)
      if (value) cookies.set(name, value)
      else cookies.delete(name)
    }
    const text = await response.text()
    const json = response.headers.get('content-type')?.includes('json') && text
    return { status: response.status, body: json ? JSON.parse(text) : text }
  }
}

async function login(email) {
  const call = visitor()
  await call('GET', '/api/v1/auth/session')
  const answer = await call('POST', '/api/v1/auth/login', { email, password: passwords[email] })
  if (answer.status !== 200) throw new Error(`Login as ${email} failed: ${answer.status}`)
  return call
}

const guest = visitor()
let r = await guest('GET', '/actuator/health')
check('health is UP', r.body.status === 'UP', r)
r = await guest('GET', '/api/v1/products?query=atta')
check('a guest finds products', r.body.totalElements > 0, r)
r = await guest('GET', '/api/v1/admin/ingestion-jobs')
check('a guest cannot open the admin area', r.status === 401, r.status)

const admin = await login('admin@nexora.local')
r = await admin('GET', '/api/v1/sources')
const source = r.body.find((s) => s.name === 'Demo CSV Feed (synthetic)')
const csv = await readFile(new URL('../samples/demo-prices.csv', import.meta.url))
async function importSample() {
  const form = new FormData()
  form.set('sourceId', String(source.id))
  form.set('file', new Blob([csv], { type: 'text/csv' }), 'demo-prices.csv')
  return (await admin('POST', '/api/v1/admin/ingestion-jobs', form)).body
}
r = await importSample()
check('import saves 11 rows and explains 4 bad ones', r.status === 'PARTIALLY_FAILED' && r.recordsSucceeded === 11 && r.recordsFailed === 4, r)
r = await importSample()
check('the same file again writes nothing', r.recordsDuplicate === 11 && r.listingsCreated === 0 && r.observationsCreated === 0, r)

const reviewer = await login('reviewer@nexora.local')
const listing = async (title) => (await guest('GET', `/api/v1/listings?query=${encodeURIComponent(title)}`)).body.content.find((l) => l.title === title)
// Ids differ between a fresh database and the live site.
const product = async (title) => (await guest('GET', `/api/v1/products?query=${encodeURIComponent(title)}`)).body.content.find((p) => p.title === title).id
const atta5 = await product('annapoorna mills whole wheat atta 5kg')
const atta10 = await product('annapoorna mills whole wheat atta 10kg')
const almonds = await product('crunchway california almonds 500g')
const rice5 = await product('harvest gold basmati rice 5kg')
const oil = await product('pureleaf sunflower oil 1l')
const bigger = await listing('Annapoorna Mills Whole Wheat Atta 25kg')
check('the 25 kg pack is not linked to a product by the rules', bigger.matchStatus !== 'MATCHED' || bigger.attributes.net_weight_g === '25000', bigger)
if (bigger.matchStatus === 'PENDING') {
  r = await reviewer('POST', `/api/v1/admin/match-reviews/${bigger.id}/decision`, { action: 'APPROVE', productId: atta10 })
  check('even a reviewer cannot link it to the 10 kg product', r.status === 409, r)
}
const unsure = await listing('Annapoorna Mills Whole Wheat Atta Pouch')
if (unsure.matchStatus === 'NEEDS_REVIEW') {
  r = await reviewer('POST', `/api/v1/admin/match-reviews/${unsure.id}/decision`, { action: 'APPROVE', productId: atta5, note: 'smoke test' })
  check('a reviewer links the unclear listing', r.status === 200 && r.body.decision === 'APPROVED', r)
} else {
  check('the unclear listing was decided earlier', unsure.matchStatus === 'MATCHED', unsure)
}

const rice = await listing('Harvest Gold Basmati Rice 1kg')
r = await guest('GET', `/api/v1/listings/${rice.id}/price-history?from=2026-12-01T00:00:00Z&to=2026-12-22T00:00:00Z`)
check('price history: 145 to 134, two drops', r.body.summary.first === 145 && r.body.summary.latest === 134 && r.body.summary.priceDrops === 2, r.body.summary)

const shopper = await login('demo@nexora.local')
const list = (await shopper('POST', '/api/v1/shopping-lists', { name: `Smoke test ${Date.now()}` })).body
try {
  for (const productId of [atta10, almonds, rice5, oil]) await shopper('POST', `/api/v1/shopping-lists/${list.id}/items`, { productId, quantity: 1 })
  r = await reviewer('GET', `/api/v1/shopping-lists/${list.id}`)
  check('another user cannot see the list', r.status === 404, r.status)
  r = await shopper('POST', `/api/v1/shopping-lists/${list.id}/optimization-runs`, { maxStores: 3 })
  const run = r.body
  const total = run.recommendedTotal
  check('the comparison recommends a plan and explains it', run.status === 'COMPLETED' && total > 0 && run.summary.length > 0, run)
  check('no other plan is cheaper', [run.baseline, run.singleStore, run.multiStore].every((p) => p.status !== 'FEASIBLE' || p.total >= total), run)
  r = await shopper('GET', `/api/v1/optimization-runs/${run.runId}`)
  check('the stored run is the same', r.body.recommendedTotal === total, r)
} finally {
  await shopper('DELETE', `/api/v1/shopping-lists/${list.id}`)
}
console.log(`All ${step} checks passed on ${base}`)
