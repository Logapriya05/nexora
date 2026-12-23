// Asks osv.dev (it includes the GitHub Advisory Database) whether a Java library that ships with the application has a
// known vulnerability. Only names and versions of public libraries are sent. High and critical ones fail the check.
//   cd backend && ./mvnw -B dependency:list -DincludeScope=runtime -DoutputFile=target/dependencies.txt
//   node scripts/check-dependencies.mjs backend/target/dependencies.txt
import { readFileSync } from 'node:fs'

// Fixed only in Spring Boot 4 and in paid releases of 3.5, and NEXORA does not use the part concerned (DECISIONS.md D41).
// ArchitectureTest fails when the code starts to use one of these classes; "without" is checked here.
const NOT_APPLICABLE = {
  'GHSA-qrf8-rpgm-gx6r': { reason: 'needs EndpointRequest or PathRequest; the rules here are plain path patterns' },
  'GHSA-pc63-qcmh-9cmg': { reason: 'needs XsltView; there are no server-side views' },
  'GHSA-j9f9-w8pj-32f8': { reason: 'needs view fragments sent as server-sent events; there are none' },
  'GHSA-53cv-4frm-9p27': { reason: 'needs WebFlux on Jetty; this is Spring MVC on Tomcat', without: 'org.springframework:spring-webflux' },
}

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
let excepted = 0
let total = 0
for (const [i, { vulns = [] }] of results.entries()) {
  for (const { id } of vulns) {
    const vulnerability = await call(`/vulns/${id}`)
    if (vulnerability.withdrawn) continue
    // Without a rating it counts as serious: better to look once too often.
    const severity = vulnerability.database_specific?.severity ?? 'UNKNOWN'
    total++
    const exception = NOT_APPLICABLE[id]
    const applies = !exception || libraries.some(({ name }) => name === exception.without)
    if (!applies) excepted++
    else if (!['LOW', 'MODERATE'].includes(severity)) serious++
    const fixes = vulnerability.affected
      ?.filter((affected) => affected.package.name === libraries[i].name)
      .flatMap((affected) => affected.ranges ?? [])
      .flatMap((range) => range.events)
      .flatMap((event) => event.fixed ?? [])
    console.log(`${severity}  ${libraries[i].name} ${libraries[i].version}  ${id}  ${vulnerability.summary?.trim() ?? ''}`)
    console.log(`    fixed in: ${fixes?.length ? [...new Set(fixes)].join(', ') : 'no version named'}`)
    if (!applies) console.log(`    not applicable: ${exception.reason}`)
  }
}
console.log(`${libraries.length} Java libraries checked: ${total} known vulnerabilities, ${excepted} not applicable, ${serious} others high or critical`)
process.exit(serious > 0 ? 1 : 0)
