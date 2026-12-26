/**
 * The transport's morphing marks — Android `TransportMorphs.kt` (#996) on
 * canvas. PaperPhysics springs, as Android: turn (stiffness 620, damping
 * ratio 1.25) for Skip/Speed, lap (330, 1.2) for Repeat.
 */
import { useEffect, useRef } from 'react'
import { animate, type AnimationPlaybackControls } from 'motion'
import { carriedFrom, REPEAT_LAP, repeatTrack, skipShapes } from './transportMorphs'

const TURN = { type: 'spring', stiffness: 620, damping: 62 } as const
const LAP = { type: 'spring', stiffness: 330, damping: 44 } as const

function prefersReducedMotion(): boolean {
  return typeof window !== 'undefined' && window.matchMedia?.('(prefers-reduced-motion: reduce)').matches
}

function getDpr(): number {
  return typeof window !== 'undefined' ? Math.max(1, window.devicePixelRatio || 1) : 1
}

function setupCanvas(canvas: HTMLCanvasElement, cssWidth: number, cssHeight: number) {
  const dpr = getDpr()
  const pxW = Math.max(1, Math.round(cssWidth * dpr))
  const pxH = Math.max(1, Math.round(cssHeight * dpr))
  if (canvas.width !== pxW) canvas.width = pxW
  if (canvas.height !== pxH) canvas.height = pxH
  const ctx = canvas.getContext('2d')
  if (ctx) ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
  return ctx
}

function inkColor(canvas: HTMLCanvasElement): string {
  return getComputedStyle(canvas).color || '#000'
}

function useThemeObserver(onTheme: () => void) {
  const cb = useRef(onTheme)
  cb.current = onTheme
  useEffect(() => {
    const obs = new MutationObserver(() => cb.current())
    obs.observe(document.documentElement, {
      attributes: true,
      attributeFilter: ['data-theme', 'data-colors', 'style', 'class'],
    })
    return () => obs.disconnect()
  }, [])
}

/** Back/Forward belt: each tap runs the arrowheads one place along. */
export function SkipGlyph({ forward, tick }: { forward: boolean; tick: number }) {
  const ref = useRef<HTMLCanvasElement>(null)
  const phase = useRef(0)
  const goal = useRef(0)
  const controls = useRef<AnimationPlaybackControls | null>(null)

  const draw = () => {
    const canvas = ref.current
    if (!canvas) return
    const ctx = setupCanvas(canvas, 24, 24)
    if (!ctx) return
    ctx.clearRect(0, 0, 24, 24)
    ctx.fillStyle = inkColor(canvas)
    ctx.save()
    if (!forward) {
      ctx.translate(24, 0)
      ctx.scale(-1, 1)
    }
    for (const head of skipShapes(phase.current)) {
      ctx.beginPath()
      ctx.moveTo(head.base, 12 - head.half)
      ctx.lineTo(head.tip, 12)
      ctx.lineTo(head.base, 12 + head.half)
      ctx.closePath()
      ctx.fill()
    }
    ctx.restore()
  }

  useThemeObserver(draw)

  useEffect(() => {
    draw()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [forward])

  useEffect(() => {
    if (tick === 0) return
    goal.current += 1
    controls.current?.stop()
    if (prefersReducedMotion()) {
      phase.current = goal.current
      draw()
      return
    }
    controls.current = animate(phase.current, goal.current, {
      ...TURN,
      onUpdate: (v) => {
        phase.current = v
        draw()
      },
      onComplete: () => {
        phase.current = goal.current
        draw()
      },
    })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [tick])

  useEffect(() => () => controls.current?.stop(), [])
  return <canvas ref={ref} className="transport-glyph" style={{ width: 24, height: 24 }} aria-hidden="true" />
}

export type RepeatShown = 'off' | 'many' | 'one'

const ONE_POINTS = [
  { x: 10.9, y: 10.5 },
  { x: 12.4, y: 9.7 },
  { x: 12.4, y: 14.3 },
]
const ONE_TOTAL_LENGTH = ONE_POINTS.slice(0, -1).reduce(
  (sum, p, j) => sum + Math.hypot(ONE_POINTS[j + 1]!.x - p.x, ONE_POINTS[j + 1]!.y - p.y),
  0,
)

/** One repeat arrow, tail to head, as a single outline along the track. */
function arrowPath(ctx: CanvasRenderingContext2D, neck: number, unit: number) {
  const length = REPEAT_LAP / 2 - 8
  const half = 1
  const heading = (s: number) => {
    const a = repeatTrack(s + 0.05)
    const b = repeatTrack(s - 0.05)
    const d = Math.hypot(a.x - b.x, a.y - b.y) || 1
    return { x: (a.x - b.x) / d, y: (a.y - b.y) / d }
  }
  const side = (s: number, off: number) => {
    const h = heading(s)
    const p = repeatTrack(s)
    return { x: (p.x - h.y * off) * unit, y: (p.y + h.x * off) * unit }
  }
  const samples = 26
  const tail = neck - length
  ctx.beginPath()
  const start = side(neck, half)
  ctx.moveTo(start.x, start.y)
  for (let i = samples - 1; i >= 0; i--) {
    const p = side(neck - length + (length * i) / samples, half)
    ctx.lineTo(p.x, p.y)
  }
  const back = heading(tail)
  const root0 = repeatTrack(tail)
  for (let i = 1; i <= 7; i++) {
    const a = (Math.PI * i) / 8
    ctx.lineTo(
      (root0.x + -back.y * (half * Math.cos(a)) - back.x * (half * Math.sin(a))) * unit,
      (root0.y + back.x * (half * Math.cos(a)) - back.y * (half * Math.sin(a))) * unit,
    )
  }
  for (let i = 0; i <= samples; i++) {
    const p = side(tail + (length * i) / samples, -half)
    ctx.lineTo(p.x, p.y)
  }
  const aheadA = repeatTrack(neck + 2)
  const aheadB = repeatTrack(neck - 0.5)
  const wayLen = Math.hypot(aheadA.x - aheadB.x, aheadA.y - aheadB.y) || 1
  const way = { x: (aheadA.x - aheadB.x) / wayLen, y: (aheadA.y - aheadB.y) / wayLen }
  const root = repeatTrack(neck)
  ctx.lineTo((root.x - -way.y * 3) * unit, (root.y + way.x * 3) * unit)
  ctx.lineTo((root.x + way.x * 3.6) * unit, (root.y + way.y * 3.6) * unit)
  ctx.lineTo((root.x + -way.y * 3) * unit, (root.y + way.x * 3) * unit)
  ctx.closePath()
  ctx.fill()
}

/** Repeat's arrows run once round their loop when the mode changes. */
export function RepeatGlyph({ shown }: { shown: RepeatShown }) {
  const ref = useRef<HTMLCanvasElement>(null)
  const last = useRef(shown)
  const lapGoal = useRef(0)
  const lap = useRef(0)
  const one = useRef(shown === 'one' ? 1 : 0)
  const controls = useRef<AnimationPlaybackControls[]>([])

  const draw = () => {
    const canvas = ref.current
    if (!canvas) return
    const cssSize = 22
    const ctx = setupCanvas(canvas, cssSize, cssSize)
    if (!ctx) return
    ctx.clearRect(0, 0, cssSize, cssSize)
    ctx.fillStyle = inkColor(canvas)
    ctx.strokeStyle = inkColor(canvas)
    const unit = cssSize / 24
    const neck = 14 - 2 * 2 + lap.current * REPEAT_LAP
    arrowPath(ctx, neck, unit)
    arrowPath(ctx, neck + REPEAT_LAP / 2, unit)
    const written = (one.current - 0.15) / 0.85
    if (written > 0) {
      let left = written
      ctx.beginPath()
      ctx.moveTo(ONE_POINTS[0]!.x * unit, ONE_POINTS[0]!.y * unit)
      for (let i = 0; i < ONE_POINTS.length - 1 && left > 0; i++) {
        const a = ONE_POINTS[i]!
        const b = ONE_POINTS[i + 1]!
        const seg = Math.hypot(b.x - a.x, b.y - a.y)
        const part = Math.min(1, (left * ONE_TOTAL_LENGTH) / seg)
        ctx.lineTo((a.x + (b.x - a.x) * part) * unit, (a.y + (b.y - a.y) * part) * unit)
        left -= seg / ONE_TOTAL_LENGTH
      }
      ctx.lineWidth = 1.6 * unit * Math.min(1, written * 4)
      ctx.lineCap = 'round'
      ctx.lineJoin = 'round'
      ctx.stroke()
    }
  }

  useThemeObserver(draw)

  useEffect(() => {
    draw()
    if (shown === last.current) return
    last.current = shown
    lapGoal.current += shown === 'off' ? -1 : 1
    controls.current.forEach((c) => c.stop())
    controls.current = []
    if (prefersReducedMotion()) {
      lap.current = lapGoal.current
      one.current = shown === 'one' ? 1 : 0
      draw()
      return
    }
    controls.current = [
      animate(lap.current, lapGoal.current, {
        ...LAP,
        onUpdate: (v) => {
          lap.current = v
          draw()
        },
      }),
      animate(one.current, shown === 'one' ? 1 : 0, {
        ...TURN,
        onUpdate: (v) => {
          one.current = v
          draw()
        },
      }),
    ]
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [shown])

  useEffect(() => () => controls.current.forEach((c) => c.stop()), [])
  return <canvas ref={ref} className="transport-glyph" style={{ width: 22, height: 22 }} aria-hidden="true" />
}

interface SpeedInkGlyph {
  id: number
  char: string
  x: number
  there: number
  side: number
  leaving: boolean
}

/**
 * The speed as figures that move: those both speeds share slide to their
 * new places, the rest roll through — up when it gets faster, down when
 * it slows (Android `SpeedGlyph`).
 */
export function SpeedGlyph({ label, speed }: { label: string; speed: number }) {
  const ref = useRef<HTMLCanvasElement>(null)
  const glyphs = useRef<SpeedInkGlyph[]>([])
  const width = useRef(0)
  const lastLabel = useRef(label)
  const lastSpeed = useRef(speed)
  const nextId = useRef(0)
  const controls = useRef<AnimationPlaybackControls[]>([])
  const rafId = useRef<number | null>(null)

  const measure = (canvas: HTMLCanvasElement) => {
    const ctx = canvas.getContext('2d')
    if (!ctx) return null
    const style = getComputedStyle(canvas)
    ctx.font = `${style.fontWeight} ${style.fontSize} ${style.fontFamily}`
    return ctx
  }

  const layout = (canvas: HTMLCanvasElement, text: string) => {
    const ctx = measure(canvas)
    if (!ctx) return { whole: 0, lefts: [] as number[] }
    const whole = ctx.measureText(text).width
    const lefts: number[] = []
    let acc = 0
    for (const ch of text) {
      lefts.push(acc - whole / 2)
      acc += ctx.measureText(ch).width
    }
    return { whole, lefts }
  }

  const draw = () => {
    const canvas = ref.current
    if (!canvas) return
    const cssW = Math.max(1, width.current)
    const cssStyleW = `${cssW}px`
    if (canvas.style.width !== cssStyleW) canvas.style.width = cssStyleW
    if (canvas.style.height !== '24px') canvas.style.height = '24px'
    const ctx = setupCanvas(canvas, cssW, 24)
    if (!ctx) return
    ctx.clearRect(0, 0, cssW, 24)
    const style = getComputedStyle(canvas)
    ctx.font = `${style.fontWeight} ${style.fontSize} ${style.fontFamily}`
    ctx.fillStyle = style.color || '#000'
    ctx.textAlign = 'left'
    ctx.textBaseline = 'middle'
    const fontSize = parseFloat(style.fontSize) || 14
    for (const glyph of glyphs.current) {
      const there = Math.min(1, Math.max(0, glyph.there))
      ctx.globalAlpha = there * there
      const y = 12 + glyph.side * (1 - there) * fontSize * 0.55
      ctx.fillText(glyph.char, cssW / 2 + glyph.x, y)
    }
    ctx.globalAlpha = 1
  }

  const scheduleDraw = () => {
    if (rafId.current != null) return
    rafId.current = window.requestAnimationFrame(() => {
      rafId.current = null
      draw()
    })
  }

  const placeAtRest = (text: string) => {
    const canvas = ref.current
    if (!canvas) return
    const { whole, lefts } = layout(canvas, text)
    width.current = whole
    glyphs.current = [...text].map((char, i) => ({
      id: nextId.current++,
      char,
      x: lefts[i]!,
      there: 1,
      side: 0,
      leaving: false,
    }))
    draw()
  }

  useThemeObserver(draw)

  // First label at rest, and re-measure once web fonts finish loading.
  useEffect(() => {
    if (glyphs.current.length === 0) placeAtRest(label)
    let cancelled = false
    if (typeof document !== 'undefined' && document.fonts?.ready) {
      void document.fonts.ready.then(() => {
        if (cancelled || controls.current.length > 0) return
        placeAtRest(lastLabel.current)
      })
    }
    return () => {
      cancelled = true
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  useEffect(() => {
    const canvas = ref.current
    if (!canvas || label === lastLabel.current) return
    const faster = speed > lastSpeed.current
    const way = faster ? 1 : -1
    const old = glyphs.current.filter((g) => !g.leaving)
    const oldText = old.map((g) => g.char).join('')
    const from = carriedFrom(oldText, label)
    const { whole, lefts } = layout(canvas, label)
    lastLabel.current = label
    lastSpeed.current = speed
    // Drop previously leaving glyphs whose onComplete will be cancelled by stop().
    controls.current.forEach((c) => c.stop())
    controls.current = []
    if (prefersReducedMotion()) {
      placeAtRest(label)
      return
    }
    const run = (glyph: SpeedInkGlyph, key: 'x' | 'there', to: number, done?: () => void) => {
      controls.current.push(
        animate(glyph[key], to, {
          ...TURN,
          onUpdate: (v) => {
            glyph[key] = v
            scheduleDraw()
          },
          onComplete: done,
        }),
      )
    }
    const going: SpeedInkGlyph[] = []
    for (let i = 0; i < old.length; i++) {
      const glyph = old[i]!
      if (!from.includes(i)) {
        glyph.leaving = true
        glyph.side = -way
        going.push(glyph)
        run(glyph, 'there', 0, () => {
          glyphs.current = glyphs.current.filter((g) => g !== glyph)
          scheduleDraw()
        })
      }
    }
    const coming: SpeedInkGlyph[] = []
    ;[...label].forEach((char, j) => {
      const x = lefts[j]!
      if (from[j]! >= 0) {
        const glyph = old[from[j]!]!
        glyph.char = char
        coming.push(glyph)
        run(glyph, 'x', x)
      } else {
        const glyph: SpeedInkGlyph = { id: nextId.current++, char, x, there: 0, side: way, leaving: false }
        coming.push(glyph)
        run(glyph, 'there', 1)
      }
    })
    glyphs.current = [...going, ...coming]
    controls.current.push(
      animate(width.current, whole, {
        ...TURN,
        onUpdate: (v) => {
          width.current = v
          scheduleDraw()
        },
      }),
    )
    draw()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [label, speed])

  useEffect(() => () => {
    controls.current.forEach((c) => c.stop())
    if (rafId.current != null) window.cancelAnimationFrame(rafId.current)
  }, [])
  return <canvas ref={ref} className="transport-glyph speed-glyph" aria-hidden="true" />
}
