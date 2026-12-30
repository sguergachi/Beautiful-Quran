import { readFileSync } from 'node:fs'

/**
 * Android's ink shaders (AGSL, `app/src/main/assets/<ink>/ink.agsl`) as the body of a
 * WebGL2 fragment shader, so both apps draw with one source. `half4 main(float2 p)`
 * becomes `vec4 ink_main(vec2 p)`; the caller adds the header and a real `main`.
 *
 * Each `uniform shader x` becomes a texture read in its own pixels, as AGSL's
 * `x.eval(p)` reads it. [decal] names the ones with nothing past their edge
 * (Android's TileMode.DECAL); the rest follow the texture's own wrap. [globals]
 * makes plain variables of the other uniforms, for a caller that sets them more
 * than once in a draw.
 *
 * @param {string} source
 * @param {{ decal?: string[], globals?: boolean }} [options]
 */
export function agslToGlsl(source, { decal = [], globals = false } = {}) {
  const children = []
  let out = source
    .replace(/\/\*[\s\S]*?\*\//g, '')
    .replace(/\/\/[^\n]*/g, '')
    .replace(/\buniform\s+shader\s+(\w+)\s*;/g, (_all, name) => {
      children.push(name)
      const read = `texture(${name}, p / vec2(textureSize(${name}, 0)))`
      // A linear read fades to nothing over the last half pixel.
      const body = decal.includes(name)
        ? `vec2 size = vec2(textureSize(${name}, 0)); vec2 on = clamp(min(p, size - p) + 0.5, 0.0, 1.0); return texture(${name}, p / size) * on.x * on.y;`
        : `return ${read};`
      return `uniform sampler2D ${name};\nvec4 ${name}_at(vec2 p) { ${body} }`
    })
    .replace(/\blayout\s*\(\s*color\s*\)\s*/g, '')
    .replace(/\b(?:half|float)([234])\b/g, 'vec$1')
    .replace(/\bhalf\b/g, 'float')
    .replace(/\bvec4\s+main\s*\(/, 'vec4 ink_main(')
  for (const name of children) out = out.replaceAll(new RegExp(`\\b${name}\\.eval\\s*\\(`, 'g'), `${name}_at(`)
  if (globals) out = out.replace(/\buniform\s+(?=float|vec)/g, '')
  if (!out.includes('vec4 ink_main(vec2 p)')) throw new Error('AGSL: no `half4 main(float2 p)`')
  const left = out.match(/\.eval\b|\bshader\b|\blayout\b|\b(?:half|float|int|short)[234]x?[234]?\b/)
  if (left) throw new Error(`AGSL: \`${left[0]}\` has no translation yet`)
  return out.split('\n').map((line) => line.trim()).filter(Boolean).join('\n')
}

/** `import body from './ink.agsl?glsl&decal=fine,coarse&globals'`. @returns {import('vite').Plugin} */
export function agsl() {
  return {
    name: 'agsl',
    enforce: 'pre',
    load(id) {
      const [file, query] = id.split('?')
      if (!file.endsWith('.agsl') || !query) return null
      const params = new URLSearchParams(query)
      if (!params.has('glsl')) return null
      this.addWatchFile(file)
      const body = agslToGlsl(readFileSync(file, 'utf8'), {
        decal: params.get('decal')?.split(',') ?? [],
        globals: params.has('globals'),
      })
      return `export default ${JSON.stringify(body)}`
    },
  }
}
