// Asks osv.dev whether an Alpine package in the finished image has a known vulnerability that a newer package fixes.
// Only names and versions of public packages are sent. The Java runtime is not an Alpine package and is not checked here.
//   docker run --rm --entrypoint cat nexora /lib/apk/db/installed > packages.txt
//   docker run --rm --entrypoint cat nexora /etc/alpine-release > release.txt
//   node scripts/check-image-packages.mjs packages.txt release.txt
import { readFileSync } from 'node:fs'

const [packagesFile, releaseFile] = process.argv.slice(2)
const ecosystem = `Alpine:v${readFileSync(releaseFile, 'utf8').trim().split('.').slice(0, 2).join('.')}`

// One block of lines per package: "V:" is the version, "o:" the source package, which the lists of vulnerabilities use.
const versions = new Map()
for (const block of readFileSync(packagesFile, 'utf8').split('\n\n')) {
  const field = (key) => block.split('\n').find((line) => line.startsWith(`${key}:`))?.slice(2)
  if (field('P')) versions.set(field('o') ?? field('P'), field('V'))
}
if (versions.size < 10) throw new Error(`Only ${versions.size} packages found in ${packagesFile}; is it the right file?`)

const packages = [...versions].map(([name, version]) => ({ package: { name, ecosystem }, version }))
const response = await fetch('https://api.osv.dev/v1/querybatch', {
  method: 'POST',
  body: JSON.stringify({
    // The last one is an old OpenSSL with known problems. Without an answer for it, "nothing found" would mean nothing.
    queries: [...packages, { package: { name: 'openssl', ecosystem }, version: '1.0.0-r0' }],
  }),
  signal: AbortSignal.timeout(30_000),
})
if (!response.ok) throw new Error(`osv.dev answered ${response.status}`)
const { results } = await response.json()
if (!results.at(-1).vulns?.length) throw new Error(`osv.dev knows no problems for ${ecosystem}; the check would be blind`)

let found = 0
for (const [i, { package: { name }, version }] of packages.entries()) {
  for (const { id } of results[i].vulns ?? []) {
    console.log(`${name} ${version}  ${id}`)
    found++
  }
}
console.log(`${packages.length} packages of ${ecosystem} checked: ${found} known vulnerabilities`)
process.exit(found > 0 ? 1 : 0)
