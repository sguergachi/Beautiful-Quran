import type { Plugin } from 'vite'
export function agslToGlsl(source: string, options?: { decal?: string[]; globals?: boolean }): string
export function agsl(): Plugin
