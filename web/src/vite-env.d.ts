/// <reference types="vite/client" />

/** Android's ink shaders, translated by scripts/agsl.mjs. */
declare module '*.agsl?glsl&decal=fine,coarse&globals' {
  const body: string
  export default body
}
declare module '*.agsl?glsl' {
  const body: string
  export default body
}
