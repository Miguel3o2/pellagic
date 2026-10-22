// Checks both halves of the application against a public vulnerability database.
//
//   Backend : resolves the Maven dependency tree and asks OSV about every jar.
//   Frontend: asks npm audit, which is the same thing for the npm tree.
//
// OSV is used rather than a vendor scanner because it needs no account, no
// database download and no build plugin, and it aggregates the GitHub, npm and
// Maven advisory feeds. The trade is that it only knows about published
// advisories — it is a check, not a guarantee.
//
//     node tools/check-dependencies.mjs            # report, exit 1 if anything is found
//     node tools/check-dependencies.mjs --allow    # report, exit 0 (for a known list)
//
// Anything it prints that is not going to be fixed should be written down in
// ENGINEERING-REVIEW.md at the repository root with a reason, so the next run
// does not have to work it out again.

import { execFileSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import { dirname, join } from 'node:path'

const here = dirname(fileURLToPath(import.meta.url))
const root = join(here, '..')
const backend = join(root, 'java-backend')
const allowFindings = process.argv.includes('--allow')

const OSV_BATCH = 'https://api.osv.dev/v1/querybatch'
const OSV_VULN = 'https://api.osv.dev/v1/vulns/'
const BATCH_SIZE = 200

function mavenDependencies() {
  const mvnw = process.platform === 'win32' ? 'mvnw.cmd' : './mvnw'
  // No -q: the listing goes to the log at INFO, and -q would silence it.
  const output = execFileSync(mvnw, ['-B', 'dependency:list'], {
    cwd: backend,
    encoding: 'utf8',
    maxBuffer: 32 * 1024 * 1024,
    shell: process.platform === 'win32',
  })

  const seen = new Map()
  for (const line of output.split(/\r?\n/)) {
    const match = line.match(/([\w.\-]+):([\w.\-]+):jar:([\w.\-]+):(\w+)/)
    if (!match) continue
    const [, group, artifact, version, scope] = match
    // Test-only and provided-scope jars never ship, so a CVE in them is not a
    // CVE in the product.
    if (scope === 'test' || scope === 'provided') continue
    seen.set(`${group}:${artifact}:${version}`, { group, artifact, version })
  }
  return [...seen.values()]
}

async function osvBatch(deps) {
  const results = []
  for (let i = 0; i < deps.length; i += BATCH_SIZE) {
    const slice = deps.slice(i, i + BATCH_SIZE)
    const response = await fetch(OSV_BATCH, {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({
        queries: slice.map((dep) => ({
          package: { ecosystem: 'Maven', name: `${dep.group}:${dep.artifact}` },
          version: dep.version,
        })),
      }),
    })
    if (!response.ok) {
      throw new Error(`OSV batch query failed: ${response.status} ${response.statusText}`)
    }
    const body = await response.json()
    body.results.forEach((result, index) => {
      results.push({ dep: slice[index], vulns: result.vulns ?? [] })
    })
  }
  return results
}

async function describeVuln(id) {
  const response = await fetch(OSV_VULN + id)
  if (!response.ok) return { id, summary: '(details unavailable)' }
  const body = await response.json()
  return { id, summary: body.summary ?? '' }
}

function npmAudit() {
  try {
    const output = execFileSync('npm', ['audit', '--json'], {
      cwd: root,
      encoding: 'utf8',
      maxBuffer: 32 * 1024 * 1024,
      shell: process.platform === 'win32',
    })
    return JSON.parse(output)
  } catch (error) {
    // npm audit exits non-zero when it finds something, and still writes JSON.
    if (error.stdout) return JSON.parse(error.stdout)
    throw error
  }
}

// A known advisory that is accepted because the vulnerable code path is not
// reachable here. The key includes the exact version: upgrading the jar while
// the advisory is still open is a different decision, and must be re-reviewed.
//
// Keep this list short. A new advisory on the same jar is not covered by this
// entry and fails the check; so does an old advisory on a different version.
const ACCEPTED = new Map([
  [
    'org.springframework:spring-webmvc:6.2.19',
    {
      ids: new Set(['GHSA-j9f9-w8pj-32f8', 'GHSA-pc63-qcmh-9cmg']),
      reviewed: '2026-10-22',
      reason:
        'JSON-only API and static single-page site; no SSE endpoint, view resolver, or server-side template rendering',
    },
  ],
])

async function main() {
  let findings = 0
  let accepted = 0

  console.log('Frontend (npm audit)')
  const audit = npmAudit()
  const advisories = Object.values(audit.vulnerabilities ?? {})
    .filter((entry) => entry.severity !== 'info')
    .map((entry) => ({ name: entry.name, severity: entry.severity, via: entry.via }))

  if (advisories.length === 0) {
    console.log('  no known vulnerabilities')
  } else {
    for (const advisory of advisories) {
      findings++
      console.log(`  ${advisory.severity.toUpperCase()}  ${advisory.name}`)
      for (const via of advisory.via) {
        if (typeof via === 'object') console.log(`      ${via.title} (${via.url})`)
      }
    }
  }

  console.log('')
  console.log('Backend (Maven tree, OSV)')

  const deps = mavenDependencies()
  const results = await osvBatch(deps)
  const hit = results.filter((result) => result.vulns.length > 0)

  if (hit.length === 0) {
    console.log(`  no known vulnerabilities across ${deps.length} jars`)
  } else {
    const cache = new Map()
    for (const { dep, vulns } of hit) {
      const key = `${dep.group}:${dep.artifact}:${dep.version}`
      const policy = ACCEPTED.get(key)
      const allowed = policy ? vulns.filter((vuln) => policy.ids.has(vuln.id)) : []
      const unexpected = vulns.filter((vuln) => !policy?.ids.has(vuln.id))

      if (allowed.length > 0) {
        accepted += allowed.length
        console.log(`  ${key}`)
        for (const vuln of allowed) {
          console.log(`      ${vuln.id}  accepted (reviewed ${policy.reviewed}): ${policy.reason}`)
        }
      }

      if (unexpected.length > 0) {
        findings++
        console.log(`  ${key}`)
        for (const vuln of unexpected) {
          if (!cache.has(vuln.id)) cache.set(vuln.id, await describeVuln(vuln.id))
          const detail = cache.get(vuln.id)
          console.log(`      ${vuln.id}  ${detail.summary}`)
        }
      }
    }
  }

  console.log('')
  if (accepted > 0) {
    console.log(
      `${accepted} accepted advisor${accepted === 1 ? 'y' : 'ies'} on the allow-list; see ENGINEERING-REVIEW.md.`,
    )
  }
  if (findings === 0) {
    console.log('No unallowed vulnerabilities.')
    return
  }

  console.log(`${findings} unallowed entr${findings === 1 ? 'y' : 'ies'} reported.`)
  if (allowFindings) {
    console.log('Exiting 0 because --allow was passed; see ENGINEERING-REVIEW.md.')
    return
  }
  process.exitCode = 1
}

main().catch((error) => {
  console.error(error)
  process.exitCode = 1
})
