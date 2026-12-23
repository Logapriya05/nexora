// Asks osv.dev (it includes the GitHub Advisory Database) whether a Java library that ships with the application has a
// known vulnerability. Only names and versions of public libraries are sent. High and critical ones fail the check.
//   cd backend && ./mvnw -B dependency:list -DincludeScope=runtime -DoutputFile=target/dependencies.txt
//   node scripts/check-dependencies.mjs backend/target/dependencies.txt
import { readFileSync } from 'node:fs'

const API = 'https://api.osv.dev/v1'

async function call(path, body) {
  const response = await fetch(API + path, {
    signal: AbortSignal.timeout(30_000),
    ...(body && { method: 'POST', body: JSON.stringify(body) }),
  })
  if (!response.ok) throw new Error(`${path} answered ${response.status}`)
  return response.json()
}

// "   org.postgresql:postgresql:jar:42.7.11:runtime -- module org.postgresql.jdbc"
const libraries = readFileSync(process.argv[2], 'utf8')
  .replace(/\u001b\[[0-9;]*m/g, '')
  .split('\n')
  .map((line) => line.trim().split(' ')[0].split(':'))
  .filter((parts) => parts.length >= 5)
  .map((parts) => ({ name: `${parts[0]}:${parts[1]}`, version: parts.at(-2) }))
if (libraries.length < 20) throw new Error(`Only ${libraries.length} libraries found in ${process.argv[2]}; is it the right file?`)

const { results } = await call('/querybatch', {
  queries: libraries.map(({ name, version }) => ({ package: { name, ecosystem: 'Maven' }, version })),
})
let serious = 0
let total = 0
for (const [i, { vulns = [] }] of results.entries()) {
  for (const { id } of vulns) {
    const vulnerability = await call(`/vulns/${id}`)
    if (vulnerability.withdrawn) continue
    // Without a rating it counts as serious: better to look once too often.
    const severity = vulnerability.database_specific?.severity ?? 'UNKNOWN'
    total++
    if (!['LOW', 'MODERATE'].includes(severity)) serious++
    const fixes = vulnerability.affected
      ?.filter((affected) => affected.package.name === libraries[i].name)
      .flatMap((affected) => affected.ranges ?? [])
      .flatMap((range) => range.events)
      .flatMap((event) => event.fixed ?? [])
    console.log(`${severity}  ${libraries[i].name} ${libraries[i].version}  ${id}  ${vulnerability.summary?.trim() ?? ''}`)
    console.log(`    fixed in: ${fixes?.length ? [...new Set(fixes)].join(', ') : 'no version named'}`)
  }
}
console.log(`${libraries.length} Java libraries checked: ${total} known vulnerabilities, ${serious} of them high or critical`)
process.exit(serious > 0 ? 1 : 0)
