import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { agslToGlsl } from '../../../../scripts/agsl.mjs'

const shader = (ink: string) =>
  readFileSync(new URL(`../../../../../app/src/main/assets/${ink}/ink.agsl`, import.meta.url), 'utf8')

describe('agslToGlsl', () => {
  it('reads a child shader in its own pixels', () => {
    const out = agslToGlsl('uniform shader field;\nhalf4 main(float2 p) { return field.eval(p); }')
    expect(out).toContain('uniform sampler2D field;')
    expect(out).toContain('vec4 ink_main(vec2 p) { return field_at(p); }')
    expect(out).toContain('return texture(field, p / vec2(textureSize(field, 0)));')
  })

  it('fades a decal to nothing at its edge, and only a decal', () => {
    const out = agslToGlsl(
      'uniform shader a; uniform shader b;\nhalf4 main(float2 p) { return a.eval(p) + b.eval(p); }', { decal: ['a'] },
    )
    expect(out).toMatch(/vec4 a_at\(vec2 p\) \{.*on\.x \* on\.y/)
    expect(out).toMatch(/vec4 b_at\(vec2 p\) \{ return texture/)
  })

  it('leaves the samplers uniform when the rest become plain variables', () => {
    const out = agslToGlsl(
      'uniform shader a;\nlayout(color) uniform half4 tint;\nhalf4 main(float2 p) { return a.eval(p) * tint; }', { globals: true },
    )
    expect(out).toContain('uniform sampler2D a;')
    expect(out).toMatch(/^vec4 tint;$/m)
  })

  it('refuses what it cannot translate, rather than ship a shader that will not compile', () => {
    expect(() => agslToGlsl('half4 main(float2 p) { return half4(short2(1), 0, 1); }')).toThrow('short2')
    expect(() => agslToGlsl('half4 other(float2 p) { return half4(0); }')).toThrow('half4 main')
  })

  it.each(['paper-ink', 'light-ink'])('translates the whole of Android\'s %s', (ink) => {
    const out = agslToGlsl(shader(ink))
    expect(out).toContain('vec4 ink_main(vec2 p)')
    expect(out).not.toMatch(/\bhalf|\bfloat[234]|\.eval/)
  })
})
