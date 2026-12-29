import { describe, expect, it } from 'vitest'
import contract from './contract.json'
import { normalizeSettings } from './settings'

/**
 * Phase-0 contract: contract.json is generated from the Kotlin Settings and
 * model sources by tools/generate_web_contract.py. Every key the web runtime
 * actually produces must be classified there as shared or web-only, and every
 * shared setting's runtime default must match Kotlin's default.
 */
describe('settings contract (generated from Kotlin)', () => {
  it('classifies every runtime settings key', () => {
    const classified = new Set([...contract.settings.shared, ...contract.settings.webOnly])
    for (const key of Object.keys(normalizeSettings())) {
      expect(classified.has(key), `settings key ${key} missing from contract.json`).toBe(true)
    }
  })

  it('matches Kotlin defaults on shared runtime settings', () => {
    const runtime = normalizeSettings() as unknown as Record<string, unknown>
    for (const [key, spec] of Object.entries(contract.settings.spec)) {
      expect(runtime[key], `default mismatch for ${key}`).toEqual(spec.default)
    }
  })

  it('keeps the shared core non-trivial', () => {
    expect(contract.settings.shared.length).toBeGreaterThanOrEqual(20)
    expect(contract.models.shared).toContain('Segment')
    expect(contract.settings.renames).toEqual({ developerModeEnabled: 'developerMode' })
    expect(Object.keys(contract.settings.enums).length).toBeGreaterThanOrEqual(8)
  })
})
