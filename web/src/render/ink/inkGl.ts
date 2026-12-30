/**
 * Android's two word inks on WebGL2: its own shaders (`app/src/main/assets`),
 * translated as the app is built (scripts/agsl.mjs), over the textures its own
 * Kotlin builds (inkFields.worker.ts). One context draws every word into one
 * hidden canvas; each word then copies its picture out.
 */
import lightBody from '../../../../app/src/main/assets/light-ink/ink.agsl?glsl&decal=fine,coarse&globals'
import paperBody from '../../../../app/src/main/assets/paper-ink/ink.agsl?glsl'
import { INK_LOOK, PAPER_INK_SHAPE, type LightInkShape } from '../../shared/WordInk'

const HEAD = `#version 300 es
precision highp float;
precision highp sampler2D;
`
/** AGSL counts pixels from the top left, GL from the bottom. */
const PLACE = `
uniform float top;
out vec4 shown;
vec2 here() { return vec2(gl_FragCoord.x, top - gl_FragCoord.y); }
`
const VERTEX = `#version 300 es
void main() { gl_Position = vec4(vec2(gl_VertexID & 1, gl_VertexID >> 1) * 4.0 - 1.0, 0.0, 1.0); }
`
const PAPER = `${HEAD}${paperBody}${PLACE}
void main() { shown = ink_main(here()); }
`

/** The most lights one word wears: the ember, the join and the glimmer. */
export const MAX_LIGHTS = 3
/** vec4s a light takes, as [LightFrame] is packed below. */
const LIGHT_VECS = 11

/**
 * Android lays each light over the page in two blends, colour by colour, which
 * no canvas over a page can do. So the word is drawn here whole, its letters on
 * the page's own colour with each light over them, and what comes out is the
 * least that, laid over that page, makes the same picture.
 */
const LIGHT = `${HEAD}${lightBody}${PLACE}
uniform vec4 lights[${MAX_LIGHTS * LIGHT_VECS}];
uniform int count;
uniform vec3 page;
uniform vec3 letters;
uniform float rest;
uniform vec4 read;
uniform vec4 opened;

float washed(vec4 wash, float x) {
  return wash.y <= 0.0 ? 1.0 : smoother(vec3((wash.x - wash.w * (x - wash.z)) / wash.y)).r;
}
void light(int i) {
  int k = i * ${LIGHT_VECS};
  glow0 = lights[k].rgb; glow1 = lights[k + 1].rgb; glow2 = lights[k + 2].rgb;
  glow3 = lights[k + 3].rgb; glow4 = lights[k + 4].rgb; glow5 = lights[k + 5].rgb;
  lightInk = vec4(lights[k + 6].rgb, 1.0);
  inkLayer = lights[k + 7].rgb; airLayer = lights[k + 8].rgb;
  tint = lights[k].a; under = lights[k + 1].a; flame = lights[k + 2].a;
  leading = lights[k + 3].a; direction = lights[k + 4].a; head = lights[k + 5].a;
  edge = lights[k + 6].a; frontShift = lights[k + 7].a; filmPhase = lights[k + 8].a;
  fineOrigin = lights[k + 9].xy; coarseScale = lights[k + 9].z; dp = lights[k + 9].w;
  definition = lights[k + 10].x; fringe = lights[k + 10].y; glass = lights[k + 10].z; film = lights[k + 10].w;
}
void main() {
  vec2 p = here();
  light(0);
  float ink = mix(rest, 1.0, washed(read, p.x));
  if (opened.y > 0.0) ink = 1.0 - (1.0 - ink) * (1.0 - washed(opened, p.x));
  vec3 seen = mix(page, letters, fine_at(p - fineOrigin).a * ink);
  for (int i = 0; i < count; i++) {
    light(i);
    bring = 0.0;
    seen *= ink_main(p).rgb;
    bring = 1.0;
    seen += ink_main(p).rgb;
  }
  seen = clamp(seen, 0.0, 1.0);
  vec3 cover = max((seen - page) / max(1.0 - page, 1e-3), (page - seen) / max(page, 1e-3));
  float alpha = ceil(clamp(max(cover.r, max(cover.g, cover.b)), 0.0, 1.0) * 255.0 - 0.25) / 255.0;
  shown = vec4(clamp(seen - page * (1.0 - alpha), 0.0, alpha), alpha);
}
`

/** A word at rest, or waiting for its ink: its letters, washed and coloured as the page would. */
const PLAIN = `${HEAD}uniform sampler2D mask;
uniform vec4 read;
uniform vec4 coat;
uniform float rest;
uniform float orange;
uniform float flash;
uniform float stroke;
uniform vec3 ink;
uniform vec3 repeat;
${PLACE}
float washed(vec4 wash, float x) {
  if (wash.y <= 0.0) return 1.0;
  float t = clamp((wash.x - wash.w * (x - wash.z)) / wash.y, 0.0, 1.0);
  return t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
}
float cover(vec2 p) { return texelFetch(mask, ivec2(p), 0).a; }
void main() {
  vec2 p = here();
  float a = cover(p);
  if (flash > 0.0) {
    float bold = a;
    for (int i = 0; i < 8; i++) {
      vec2 at = p + stroke * vec2(cos(0.7853982 * float(i)), sin(0.7853982 * float(i)));
      bold = max(bold, texture(mask, at / vec2(textureSize(mask, 0))).a);
    }
    a = mix(a, bold, flash);
  }
  float alpha = mix(rest, 1.0, washed(read, p.x));
  float share = max(orange * washed(coat, p.x), flash);
  alpha = mix(alpha, 1.0, share) * a;
  shown = vec4(mix(ink, repeat, share) * alpha, alpha);
}
`

export type Rgb = readonly [number, number, number]

/** A word's letters alone, on the GPU. Sizes and pads are device px. */
export interface PlainPicture {
  kind: 'plain'
  mask: WebGLTexture
  width: number
  height: number
}

/** A word's paper ink, on the GPU. Sizes and pads are device px. */
export interface PaperPicture {
  kind: 'paper'
  field: WebGLTexture
  normals: WebGLTexture
  width: number
  height: number
  letterDuration: number
  unit: number
}
/** A word's light, on the GPU. */
export interface LightPicture {
  kind: 'light'
  fine: WebGLTexture
  coarse: WebGLTexture
  width: number
  height: number
  /** Device px from the picture's corner to [fine]'s. */
  inset: number
  shape: LightInkShape
}
export type WordPicture = PlainPicture | PaperPicture | LightPicture

export interface PlainFrame {
  /** Unread letters' alpha. */
  rest: number
  read: Wash | null
  rtl: boolean
  ink: Rgb
  /** The repeat's colour, how much of it lies on the word, and how far it has washed. */
  repeat: Rgb
  orange: number
  coat: Wash | null
  flash: number
  /** Device px the search hit's stroke stands out from the letter. */
  stroke: number
}

/** One frame of paper ink: the shader's own uniforms, by name. */
export interface PaperFrame {
  progress: number
  wet: number
  repeatPass: number
  repeatTint: number
  retained: number
  underProgress: number
  underWet: number
  underUnread: number
  evaporation: number
  unreadAlpha: number
  weight: number
  leadEntry: number
  dryInk: Rgb
  repeatColor: Rgb
  origin: readonly [number, number]
  fibreOffset: ArrayLike<number>
}

/** Fresh carbon ink, darker than dry (Android `PaperInkStyle.wetInk`). */
const WET_INK: Rgb = [6 / 255, 7 / 255, 8 / 255]

/** A soft edge [edge] px wide whose head is [head] px in from [start]. */
export interface Wash {
  head: number
  edge: number
  start: number
}

export interface Light {
  flame: boolean
  tint: number
  /** How far the letters beneath are read. */
  under: number
  color: Rgb
  wash: Wash
  /** What is left of it, 1 while lit. */
  layer: number
  glow: Float32Array
  inkLayer: Float32Array
  airLayer: Float32Array
  frontShift: number
}

export interface LightFrame {
  page: Rgb
  letters: Rgb
  rest: number
  rtl: boolean
  /** How far the letters are read, null when they all are. */
  read: Wash | null
  /** The opening letter's own ink, laid as the voice held it in the word before. */
  opened: Wash | null
  lights: readonly Light[]
  density: number
}

class Program {
  private readonly at = new Map<string, WebGLUniformLocation | null>()
  readonly program: WebGLProgram
  constructor(private readonly gl: WebGL2RenderingContext, fragment: string) {
    this.program = gl.createProgram()
    for (const [type, source] of [[gl.VERTEX_SHADER, VERTEX], [gl.FRAGMENT_SHADER, fragment]] as const) {
      const shader = gl.createShader(type)!
      gl.shaderSource(shader, source)
      gl.compileShader(shader)
      gl.attachShader(this.program, shader)
    }
    gl.linkProgram(this.program)
  }
  /** Null while the driver is still at it. */
  linked(parallel: { COMPLETION_STATUS_KHR: number } | null): boolean | null {
    const { gl, program } = this
    if (parallel && !gl.getProgramParameter(program, parallel.COMPLETION_STATUS_KHR)) return null
    if (gl.getProgramParameter(program, gl.LINK_STATUS)) return true
    if (!gl.isContextLost()) {
      const logs = gl.getAttachedShaders(program)?.map((shader) => gl.getShaderInfoLog(shader)) ?? []
      console.error('Ink shader:', gl.getProgramInfoLog(program), ...logs)
    }
    return false
  }
  uniform(name: string): WebGLUniformLocation | null {
    let location = this.at.get(name)
    if (location === undefined) this.at.set(name, location = this.gl.getUniformLocation(this.program, name))
    return location
  }
  floats(values: Record<string, number>): void {
    for (const name in values) this.gl.uniform1f(this.uniform(name), values[name]!)
  }
}

export class InkGl {
  readonly canvas: HTMLCanvasElement
  private readonly gl: WebGL2RenderingContext
  private readonly parallel: { COMPLETION_STATUS_KHR: number } | null
  private readonly programs: { plain?: Program; paper?: Program; light?: Program } = {}
  private readonly linked = new Set<string>()
  private readonly lights = new Float32Array(MAX_LIGHTS * LIGHT_VECS * 4)
  private substrate: WebGLTexture | null = null
  lost = false

  /** Null where the ink cannot be drawn well: no WebGL2, or only a processor to draw it with. */
  static open(onLost: () => void): InkGl | null {
    const canvas = document.createElement('canvas')
    const gl = canvas.getContext('webgl2', {
      alpha: true, premultipliedAlpha: true, antialias: false, depth: false, stencil: false,
      failIfMajorPerformanceCaveat: true,
    })
    return gl ? new InkGl(canvas, gl, onLost) : null
  }

  private constructor(canvas: HTMLCanvasElement, gl: WebGL2RenderingContext, onLost: () => void) {
    this.canvas = canvas
    this.gl = gl
    this.parallel = gl.getExtension('KHR_parallel_shader_compile')
    gl.disable(gl.BLEND)
    gl.pixelStorei(gl.UNPACK_ALIGNMENT, 1)
    canvas.addEventListener('webglcontextlost', (event) => {
      // Without this the browser never gives it back.
      event.preventDefault()
      this.lost = true
      onLost()
    }, { once: true })
  }

  /** Whether [kind] can be drawn now: null while its shader compiles, false if it never will. */
  ready(kind: WordPicture['kind']): boolean | null {
    if (this.lost) return false
    if (this.linked.has(kind)) return true
    const program = this.programs[kind] ??= new Program(this.gl, kind === 'plain' ? PLAIN : kind === 'paper' ? PAPER : LIGHT)
    const linked = program.linked(this.parallel)
    if (linked) this.linked.add(kind)
    return linked
  }

  /** RGBA bytes as a texture, read between its pixels. */
  texture(pixels: ArrayBufferView, width: number, height: number): WebGLTexture {
    return this.upload(pixels, width, height, this.gl.RGBA8, this.gl.RGBA, this.gl.CLAMP_TO_EDGE)
  }

  /** The page's paper, which every word's fringe wicks into. */
  paper(alpha: Int8Array, size: number): void {
    this.substrate = this.upload(alpha, size, size, this.gl.ALPHA, this.gl.ALPHA, this.gl.REPEAT)
  }

  private upload(
    pixels: ArrayBufferView, width: number, height: number, stored: number, format: number, wrap: number,
  ): WebGLTexture {
    const { gl } = this
    const texture = gl.createTexture()
    gl.activeTexture(gl.TEXTURE0)
    gl.bindTexture(gl.TEXTURE_2D, texture)
    const bytes = new Uint8Array(pixels.buffer, pixels.byteOffset, pixels.byteLength)
    gl.texImage2D(gl.TEXTURE_2D, 0, stored, width, height, 0, format, gl.UNSIGNED_BYTE, bytes)
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR)
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR)
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, wrap)
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, wrap)
    return texture
  }

  free(picture: WordPicture): void {
    if (this.lost) return
    if (picture.kind === 'plain') {
      this.gl.deleteTexture(picture.mask)
    } else if (picture.kind === 'paper') {
      this.gl.deleteTexture(picture.field)
      this.gl.deleteTexture(picture.normals)
    } else {
      this.gl.deleteTexture(picture.fine)
      this.gl.deleteTexture(picture.coarse)
    }
  }

  private begin(program: Program, width: number, height: number, textures: readonly (readonly [string, WebGLTexture])[]): void {
    const { gl, canvas } = this
    if (canvas.width < width) canvas.width = width
    if (canvas.height < height) canvas.height = height
    gl.viewport(0, canvas.height - height, width, height)
    gl.useProgram(program.program)
    gl.uniform1f(program.uniform('top'), canvas.height)
    textures.forEach(([name, texture], unit) => {
      gl.activeTexture(gl.TEXTURE0 + unit)
      gl.bindTexture(gl.TEXTURE_2D, texture)
      gl.uniform1i(program.uniform(name), unit)
    })
  }

  /** Draws [word]'s letters in the top left corner of [canvas]. */
  drawPlain(word: PlainPicture, frame: PlainFrame): void {
    const { gl } = this
    const program = this.programs.plain!
    this.begin(program, word.width, word.height, [['mask', word.mask]])
    program.floats({ rest: frame.rest, orange: frame.orange, flash: frame.flash, stroke: frame.stroke })
    const direction = frame.rtl ? -1 : 1
    const wash = (name: string, at: Wash | null) =>
      gl.uniform4f(program.uniform(name), at?.head ?? 0, at?.edge ?? 0, at?.start ?? 0, direction)
    wash('read', frame.read)
    wash('coat', frame.coat)
    gl.uniform3f(program.uniform('ink'), ...frame.ink)
    gl.uniform3f(program.uniform('repeat'), ...frame.repeat)
    gl.drawArrays(gl.TRIANGLES, 0, 3)
  }

  /** Draws [word] in the top left corner of [canvas]. */
  drawPaper(word: PaperPicture, frame: PaperFrame): void {
    const { gl } = this
    const program = this.programs.paper!
    const fibres = INK_LOOK.paperInkFibreFringe && this.substrate != null
    this.begin(program, word.width, word.height, [
      ['field', word.field], ['normals', word.normals], ['substrate', this.substrate ?? word.normals],
    ])
    program.floats({
      progress: frame.progress, wet: frame.wet, repeatPass: frame.repeatPass, repeatTint: frame.repeatTint,
      retained: frame.retained, underProgress: frame.underProgress, underWet: frame.underWet,
      underUnread: frame.underUnread, evaporation: frame.evaporation, unreadAlpha: frame.unreadAlpha,
      weight: frame.weight, leadEntry: frame.leadEntry,
      reflectionStrength: INK_LOOK.paperInkReflection, lightSoftness: 0, lead: INK_LOOK.paperInkLeadFade * 2,
      spreadMethod: INK_LOOK.paperInkFlowing ? 1 : 0, fibreFringe: fibres ? 1 : 0,
      fieldScale: PAPER_INK_SHAPE.scale, aa: PAPER_INK_SHAPE.aa, unit: word.unit, letterDuration: word.letterDuration,
    })
    gl.uniform4f(program.uniform('dryInk'), ...frame.dryInk, 1)
    gl.uniform4f(program.uniform('wetInk'), ...WET_INK, 1)
    gl.uniform4f(program.uniform('repeatColor'), ...frame.repeatColor, 1)
    gl.uniform2f(program.uniform('origin'), ...frame.origin)
    gl.uniform2f(program.uniform('fibreOffset'), frame.fibreOffset[0]!, frame.fibreOffset[1]!)
    gl.drawArrays(gl.TRIANGLES, 0, 3)
  }

  /** Draws [word], letters and light, in the top left corner of [canvas]. */
  drawLight(word: LightPicture, frame: LightFrame): void {
    const { gl, lights } = this
    const program = this.programs.light!
    this.begin(program, word.width, word.height, [['fine', word.fine], ['coarse', word.coarse]])
    const direction = frame.rtl ? -1 : 1
    const count = Math.min(MAX_LIGHTS, frame.lights.length)
    const put = (at: number, rgb: ArrayLike<number>, from: number, w: number) => {
      lights[at] = rgb[from]!
      lights[at + 1] = rgb[from + 1]!
      lights[at + 2] = rgb[from + 2]!
      lights[at + 3] = w
    }
    // The first is set up even when unlit: the letters are read by it.
    for (let i = 0; i < Math.max(1, count); i++) {
      const k = i * LIGHT_VECS * 4
      const light = frame.lights[i]
      if (light) {
        const scalars = [light.tint, light.under, light.flame ? 1 : 0, light.wash.start, direction, light.wash.head]
        scalars.forEach((w, level) => put(k + level * 4, light.glow, level * 3, w))
        put(k + 24, light.color, 0, light.wash.edge)
        put(k + 28, light.inkLayer, 0, light.frontShift)
        put(k + 32, light.airLayer, 0, (1 - light.layer) * INK_LOOK.filmDry)
        // Not a repeat's: orange has no blue to throw, only one red rim.
        lights.set([INK_LOOK.definition, light.flame ? 0 : INK_LOOK.fringe, INK_LOOK.glass, INK_LOOK.film], k + 40)
      }
      lights.set([word.inset, word.inset, 1 / word.shape.cell, frame.density], k + 36)
    }
    gl.uniform4fv(program.uniform('lights'), lights)
    gl.uniform1i(program.uniform('count'), count)
    gl.uniform3f(program.uniform('page'), ...frame.page)
    gl.uniform3f(program.uniform('letters'), ...frame.letters)
    gl.uniform1f(program.uniform('rest'), frame.rest)
    const wash = (name: string, at: Wash | null) =>
      gl.uniform4f(program.uniform(name), at?.head ?? 0, at?.edge ?? 0, at?.start ?? 0, direction)
    wash('read', frame.read)
    wash('opened', frame.opened)
    gl.drawArrays(gl.TRIANGLES, 0, 3)
  }
}
