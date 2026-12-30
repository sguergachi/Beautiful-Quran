// App state. Every edit goes through mutate(): one undo step (or folded into
// the previous one for drags and slider moves), a resolved spec for the
// preview, and an ordered autosave to the server.
import { create } from "zustand";
import { api, SaveConflict } from "../lib/api.ts";
import { backoff, merge3, decideDraft, draftKey, encodeDraft, fitsKeepalive, parseDraft } from "../lib/safety.ts";
import * as E from "../lib/edit.ts";
import { applyVersePlan, nextVerseRange, verseRange, type VerseAction } from "../lib/verses.ts";
import { clamp, plateLook, resolve, soundOnset, takeKey } from "../lib/model.ts";
import { loadSubmitted, recordingReference, saveSubmitted, staleRecordingFields } from "../lib/recorded.ts";
import type { Ease, Emulator, ExportFile, ExportOptions, Geo, Job, Meta, Plate, RawSpec, Selection, Spec, SpecStatus, Timeline, Wave } from "../lib/types.ts";
import { clock, media } from "./clock.ts";
import { sound } from "./sound.ts";
import { videoSlug } from "../lib/videos.ts";
import { activeContext, INSPECTOR, selectionContext, type InspectorContext } from "../lib/inspector.ts";

export type Tab = "animate" | "recording" | "look";
export interface UI {
  leftW: number; rightW: number; tlH: number; labelW: number; hideL: boolean; hideR: boolean;
  tab: Tab; pps: number; fit: boolean; collapsed: Record<string, boolean>;
}
export type Panel = null | "emulators" | "jobs" | "help" | "export" | "history";
export interface Toast { id: number; msg: string; kind: "info" | "error" | "ok" }
type SaveState = "saved" | "dirty" | "saving" | "error" | "conflict";

const UI_DEFAULTS: UI = { leftW: 248, rightW: 340, tlH: 260, labelW: 136, hideL: false, hideR: false, tab: "animate", pps: 60, fit: false, collapsed: {} };
function loadUI(): UI {
  try { return { ...UI_DEFAULTS, ...JSON.parse(localStorage.getItem("promo.ui") || "{}"), tab: "animate" }; } catch { return UI_DEFAULTS; }
}

function loadExport(): ExportOptions | null {
  try { return JSON.parse(localStorage.getItem("promo.export") || "null"); } catch { return null; }
}

interface St {
  meta: Meta | null; specs: SpecStatus[]; name: string | null; raw: RawSpec | null; spec: Spec | null;
  geo: Geo | null; plate: Plate | null; tl: Timeline | null; wave: Wave | null; sel: Selection; clipboard: E.Clip[] | null;
  undo: string[]; redo: string[]; saveState: SaveState; saveError: string | null;
  rev: string | null;                   // the server's revision this edit is made against (a stale save is refused, never written)
  conflict: { raw: RawSpec; rev: string } | null;   // what the server holds when a save found it changed elsewhere
  jobs: Job[]; emus: Emulator[]; booting: Job[]; emusLoaded: boolean;
  exact: string | null; ui: UI; panel: Panel; toasts: Toast[]; fatal: string | null;
  verseBusy: boolean; verseError: string | null;
  exportOpts: ExportOptions | null;     // the editor's export settings (localStorage), defaults from meta
  inspector: InspectorContext | null;
}

export const useStore = create<St>(() => ({
  meta: null, specs: [], name: null, raw: null, spec: null, geo: null, plate: null, tl: null, wave: null, sel: null, clipboard: null,
  undo: [], redo: [], saveState: "saved", saveError: null, rev: null, conflict: null, jobs: [], emus: [], booting: [], emusLoaded: false,
  exact: null, ui: loadUI(), panel: null, toasts: [], fatal: null,
  verseBusy: false, verseError: null,
  exportOpts: loadExport(),
  inspector: null,
}));
const get = useStore.getState, set = useStore.setState;

let session = 0;                       // bumps on open: late answers for another video are dropped
let saved: string | null = null;       // the JSON last written for this video
let saveChain: Promise<unknown> = Promise.resolve();
let saveTimer: number | undefined, plateTimer: number | undefined;
let retryTimer: number | undefined, retryAttempt = 0, draftTimer: number | undefined;
let coalesce: { key: string; at: number } | null = null;
let lastLook = "", lastGeoKey = "";
let lastTimelineKey = "", verseRequest = 0;

clock.bind(() => {
  const s = get();
  return {
    spec: s.spec, hasClip: !!s.geo?.clip, hasPlate: !!s.plate, offset: +(s.spec?.background.offset || 0), audio: s.geo?.audio ?? null,
    onset: s.spec ? soundOnset(s.spec, s.geo?.take?.lead ?? 1) : 0,
  };
});

// -------------------------------------------------------------- feedback

let toastId = 0;
export function toast(msg: string, kind: Toast["kind"] = "info", ms = 3200) {
  const id = ++toastId;
  set({ toasts: [...get().toasts, { id, msg, kind }].slice(-4) });
  setTimeout(() => set({ toasts: get().toasts.filter((x) => x.id !== id) }), kind === "error" ? Math.max(ms, 6000) : ms);
}
export function setUI(patch: Partial<UI>) {
  const ui = { ...get().ui, ...patch };
  if (patch.pps != null && patch.fit == null) ui.fit = false;
  if (innerWidth <= 1000) {
    if (patch.hideL === false) ui.hideR = true;
    else if (patch.hideR === false) ui.hideL = true;
  }
  set({ ui, ...(patch.tab ? { inspector: null } : {}) });
  localStorage.setItem("promo.ui", JSON.stringify(ui));
}
export const openPanel = (panel: Panel) => set({ panel: get().panel === panel ? null : panel });

/** Open a focused inspector after an action. Compact gestures keep the timeline exposed. */
export function inspect(context: InspectorContext, reveal = innerWidth > 1000) {
  const tab = INSPECTOR[context].tab;
  if (get().ui.tab !== tab || (reveal && get().ui.hideR)) setUI({ tab, ...(reveal ? { hideR: false } : {}) });
  set({ inspector: context, ...(context === "keys" || context === "clip" ? {} : { sel: null }) });
}
export function inspectSelection(reveal = innerWidth > 1000) {
  const context = selectionContext(get().sel);
  if (context) inspect(context, reveal);
}
export function revealInspector() {
  const s = get(), context = selectionContext(s.sel) ?? activeContext(s.inspector, s.sel);
  if (context) inspect(context, true); else setUI({ hideR: false });
}

// -------------------------------------------------------------- context

export function ctx(): E.Ctx {
  const s = get();
  return { spec: s.spec!, props: s.meta!.props, fps: s.spec?.fps || 60 };
}
const snapshot = () => JSON.stringify(get().raw);

// -------------------------------------------------------------- edits

// One undo step; edits sharing a `key` within 0.9 s (a slider drag, a scroll
// zoom) fold together, and a drag ("drag:…") folds for its whole gesture.
export function mutate(fn: (raw: RawSpec, c: E.Ctx) => void, key: string | null = null) {
  const { raw, meta } = get();
  if (!raw || !meta) return;
  const before = JSON.stringify(raw), draft = JSON.parse(before) as RawSpec;
  fn(draft, ctx());
  const after = JSON.stringify(draft);
  if (after === before) return;
  const now = performance.now();
  const join = key && coalesce && coalesce.key === key && (key.startsWith("drag:") || now - coalesce.at < 900);
  const undo = join ? get().undo : [...get().undo, before].slice(-200);
  coalesce = key ? { key, at: now } : null;
  commit(draft, undo, join ? get().redo : []);
}
export function endGesture() { coalesce = null; }

function commit(draft: RawSpec, undo: string[], redo: string[]) {
  const spec = resolve(draft, get().meta!);
  const editChanged = JSON.stringify(get().spec?.edit) !== JSON.stringify(spec.edit);
  set({ raw: draft, spec, undo, redo, exact: null, saveState: "dirty" });
  if (editChanged || clock.t > spec.duration) clock.seek(Math.min(clock.t, spec.duration)); else clock.emit();
  clearTimeout(saveTimer);
  saveTimer = window.setTimeout(save, 450);
  clearTimeout(draftTimer);
  draftTimer = window.setTimeout(writeDraft, 150);                     // unsaved edits are also kept in this browser until the server has them
  if (plateLook(spec) !== lastLook) { clearTimeout(plateTimer); plateTimer = window.setTimeout(loadPlate, 350); }
}

export function undo() {
  const { undo: u, redo: r } = get();
  if (!u.length) return;
  coalesce = null;
  const prev = JSON.parse(u[u.length - 1]);
  set({ sel: null });
  commit(prev, u.slice(0, -1), [...r, snapshot()]);
}
export function redo() {
  const { undo: u, redo: r } = get();
  if (!r.length) return;
  coalesce = null;
  const next = JSON.parse(r[r.length - 1]);
  set({ sel: null });
  commit(next, [...u, snapshot()], r.slice(0, -1));
}

// -------------------------------------------------------------- saving

// Saves run one after another, so a slow early PUT never lands after a later one.
// Each is made against the revision the edit started from: if the video was saved
// elsewhere meanwhile the server refuses it (a conflict you resolve), and a save
// that fails for any other reason is retried until it lands. Until then the edit
// is also held in this browser (a draft) and the tab warns before it closes.
export function save(): Promise<boolean> {
  clearTimeout(saveTimer);
  const { name, raw } = get();
  if (!name || !raw) return Promise.resolve(true);
  if (get().saveState === "conflict") return Promise.resolve(false);      // resolve the conflict first
  const body = JSON.stringify(raw), mine = session;
  const task = saveChain.catch(() => {}).then(async () => {
    if (mine !== session) return;
    if (saved === body) { if (body === snapshot()) { set({ saveState: "saved" }); clearDraft(name); } return; }
    set({ saveState: "saving" });
    const r = await api.save(name, body, get().rev);
    if (mine !== session) return;
    saved = body;
    retryAttempt = 0; clearTimeout(retryTimer);
    set({ rev: r.rev, saveState: body === snapshot() ? "saved" : "dirty", saveError: null, specs: get().specs.map((x) => (x.name === name ? r.status : x)) });
    if (body === snapshot()) clearDraft(name); else writeDraft();
    const s = get().spec!;
    if (geoKey(s) !== lastGeoKey) await loadGeometry();
    else if (timelineKey(s) !== lastTimelineKey) void loadTimeline();
  });
  saveChain = task;
  return task.then(() => true, (e: Error) => {
    if (mine !== session) return false;
    writeDraft();
    if (e instanceof SaveConflict && e.by === "agent" && saved) {       // the user and an agent edited at once: keep both
      takeServer(e.raw, e.rev);
      return save();
    }
    if (e instanceof SaveConflict) {
      clearTimeout(retryTimer);
      set({ saveState: "conflict", conflict: { raw: e.raw, rev: e.rev }, saveError: e.message });
      toast("This video was changed elsewhere. Your edits are safe: choose Keep mine or Load theirs.", "error", 8000);
    } else {
      set({ saveState: "error", saveError: e.message });
      if (!retryTimer) toast("Not saved: " + e.message + " Retrying…", "error");
      scheduleRetry();
    }
    return false;
  });
}

function scheduleRetry() {
  clearTimeout(retryTimer);
  retryTimer = window.setTimeout(() => { retryTimer = undefined; if (get().saveState === "error") void save(); }, backoff(retryAttempt++));
}

// ---- agents (server: mcp.py)
/** Take up what the server holds, keeping any unsaved edits of mine on top, as one undo step. */
function takeServer(serverRaw: RawSpec, rev: string) {
  const { raw, undo: u } = get();
  if (!raw || !saved) return;
  const theirs = JSON.stringify(serverRaw);
  const merged = merge3(JSON.parse(saved) as RawSpec, raw, serverRaw);
  const before = JSON.stringify(raw), after = JSON.stringify(merged);
  saved = theirs;
  coalesce = null;
  set({ rev, sel: null });
  if (after !== before) commit(merged, [...u, before].slice(-200), []);
  if (after === theirs) { clearTimeout(saveTimer); clearDraft(get().name!); set({ saveState: "saved", saveError: null }); }
  void loadGeometry();
}

const TAB = Math.random().toString(36).slice(2, 10);
let liveTimer: number | undefined;
/** Tell the studio what this tab shows, and take up an agent's edit to the open video. */
export async function pollLive() {
  clearTimeout(liveTimer);
  try {
    const { name, rev, saveState, sel } = get(), mine = session;
    const r = await api.live({ tab: TAB, name, sel, t: Math.round(clock.t * 1000) / 1000, playing: clock.playing,
      dirty: saveState !== "saved", visible: document.visibilityState === "visible" });
    // Only when idle: unsaved edits meet the agent's in save(), and a drag is never pulled from under the pointer.
    if (name && mine === session && r.by === "agent" && r.rev !== get().rev && get().saveState === "saved" && !coalesce?.key.startsWith("drag:")) {
      const now = await api.spec(name);
      if (mine === session && get().rev === rev && get().saveState === "saved") {
        takeServer(now.raw, now.rev);
        await refreshSpecs();
        toast(`Agent: ${r.note}`, "ok", 5000);
      }
    }
  } catch { /* the server may be restarting: keep polling */ }
  liveTimer = window.setTimeout(pollLive, 1000);
}

// ---- the browser's copy of unsaved edits
function writeDraft() {
  const { name, raw, rev } = get();
  if (!name || !raw) return;
  try {
    if (JSON.stringify(raw) === saved) localStorage.removeItem(draftKey(name));
    else localStorage.setItem(draftKey(name), encodeDraft(rev, raw));
  } catch { /* private mode or a full quota: the server save is still the primary copy */ }
}
function clearDraft(name: string) { try { localStorage.removeItem(draftKey(name)); } catch { /* ignore */ } }

/** Another window saved this video first. Keep mine: the other version goes to the history, mine is saved.
 *  Load theirs: mine goes to the history and the other version is opened. Nothing is ever dropped. */
export async function resolveConflict(choice: "mine" | "theirs") {
  const { name, raw, conflict } = get();
  if (!name || !raw || !conflict) return;
  try {
    if (choice === "mine") {
      await api.stash(name, conflict.raw, "replaced");
      saved = null;
      set({ rev: conflict.rev, conflict: null, saveState: "dirty", saveError: null });
      await save();
    } else {
      await api.stash(name, raw, "unsaved");
      clearDraft(name);
      set({ conflict: null, saveState: "saved", saveError: null });
      await open(name, { discard: true });
      toast("Loaded the other version. Your edits are kept in Version history.", "ok", 6000);
    }
  } catch (e) {
    toast("Could not resolve it: " + (e as Error).message, "error");
  }
}

const geoKey = (s: Spec) => [takeKey(s), s.aspect, s.phone.color].join("|");
const timelineKey = (s: Spec) => JSON.stringify([takeKey(s), s.app.seconds, Math.max(...s.edit.map((p) => p.out))]);

if (typeof window !== "undefined") {
  // Autosave must survive a closed tab: flush the debounced save when the
  // page hides, keep a local draft, and beacon the save when the page is going away.
  addEventListener("visibilitychange", () => { if (document.visibilityState === "hidden") { writeDraft(); void save(); } });
  addEventListener("pagehide", () => {
    const { name, saveState, rev } = get();
    if (!name) return;
    writeDraft();                                                     // synchronous: survives even if the beacon cannot be sent
    if (saveState === "saved" || saveState === "conflict") return;
    clearTimeout(saveTimer);
    const body = snapshot();
    if (!fitsKeepalive(body)) return;                                 // too big to beacon: the draft above holds it
    void api.save(name, body, rev, true).catch(() => {});
  });
  addEventListener("online", () => { if (get().saveState === "error") { retryAttempt = 0; void save(); } });
}

// -------------------------------------------------------------- loading

let started = false;
export async function init() {
  if (started) return;                 // StrictMode mounts twice in development
  started = true;
  try {
    const meta = await api.meta();
    set({ meta });
    await refreshSpecs();
    const last = localStorage.getItem("promo.last");
    const first = get().specs.find((s) => s.name === last) || get().specs[0];
    if (first) await open(first.name);
    pollJobs(); pollEmus(); void pollLive();
  } catch (e) {
    set({ fatal: (e as Error).message });
  }
}

export async function refreshSpecs() { set({ specs: await api.specs() }); }

export async function open(name: string, opts: { discard?: boolean } = {}) {
  clock.pause();
  if (!opts.discard && get().name && !(await save())) { toast("Save failed, so this video stays open. Retry from the save status.", "error"); return; }
  const mine = ++session;
  try {
    const r = await api.spec(name);
    if (mine !== session) return;
    clearTimeout(saveTimer); clearTimeout(plateTimer); clearTimeout(retryTimer); retryTimer = undefined; retryAttempt = 0;
    coalesce = null; lastLook = ""; lastGeoKey = ""; lastTimelineKey = ""; verseRequest++;
    const spec = resolve(r.raw, get().meta!);
    // New specs may contain just a title; editing always needs real pieces.
    r.raw.edit = spec.edit.map((p) => ({ ...p }));
    saved = JSON.stringify(r.raw);
    set({ name, raw: r.raw, spec, rev: r.rev, conflict: null, geo: null, plate: null, tl: null, wave: null, sel: null, inspector: null, undo: [], redo: [], exact: null, saveState: "saved", saveError: null, verseBusy: false, verseError: null });
    localStorage.setItem("promo.last", name);
    await recoverDraft(name, r.raw, r.rev);
    clock.t = 0;
    await Promise.all([loadGeometry(), loadPlate()]);
    clock.seek(0);
  } catch (e) {
    toast("Could not open " + name + ": " + (e as Error).message, "error");
  }
}

/** Unsaved edits left in this browser (a crash, a failed save): put them back, or keep them aside if the video was saved elsewhere since. */
async function recoverDraft(name: string, serverRaw: RawSpec, serverRev: string) {
  let draft = null;
  try { draft = parseDraft(localStorage.getItem(draftKey(name))); } catch { /* no storage */ }
  const what = decideDraft(draft, serverRaw, serverRev);
  if (!draft || what === "none") { if (draft) clearDraft(name); return; }
  if (what === "adopt") {
    const spec = resolve(draft.raw, get().meta!);
    draft.raw.edit = spec.edit.map((p) => ({ ...p }));
    set({ raw: draft.raw, spec, saveState: "dirty" });
    clearTimeout(saveTimer); saveTimer = window.setTimeout(save, 450);
    toast("Recovered unsaved edits from this browser.", "ok", 6000);
  } else {
    try { await api.stash(name, draft.raw, "unsaved"); clearDraft(name); } catch { return; }
    toast("This video was saved elsewhere since you last edited it. Your unsaved copy is in Version history.", "info", 9000);
  }
}

export async function loadGeometry() {
  const { name, spec } = get();
  if (!name || !spec) return;
  const mine = session, key = geoKey(spec);
  void loadTimeline();
  const geo = await api.geometry(name);
  if (mine !== session || geoKey(get().spec!) !== key) return;
  lastGeoKey = key;
  media.frame.src = geo.frame;
  if (geo.clip) {
    const src = previewSrc(geo)!;
    if (!media.screen.src.endsWith(src)) { media.screen.src = src; }
    if (!media.audio.src.endsWith(geo.audio!)) media.audio.src = geo.audio!;
  } else {
    media.screen.removeAttribute("src"); media.audio.removeAttribute("src"); media.screen.load(); media.audio.load();
  }
  void sound.load(geo.clip ? geo.audio : null);       // decoded once: playback then never waits on the network
  if (geo.clip && !geo.preview && geo.preview_pending) watchPreview(name, key);
  set({ geo });
  clock.seek(clock.t);
  void loadWave(geo.peaks);
}

// The picture the preview plays. The light copy (preview.py, PREVIEW_HEIGHT
// tall: a quarter of the pixels to decode, already area-scaled) while the
// stage shows the phone's screen no taller than that in device pixels; the
// full recording when it is shown taller (a big window, a HiDPI screen, a
// close zoom), so the picture is never stretched up into blur.
export const PREVIEW_HEIGHT = 1600;
let screenNeed = 0;       // device px the phone's screen reaches at its largest on the stage (0: not yet known)
export function previewSrc(geo: Geo | null): string | null {
  if (!geo?.clip) return null;
  return geo.preview && screenNeed > 0 && screenNeed <= PREVIEW_HEIGHT * 1.05 ? geo.preview : geo.clip;
}
/** The stage reports how tall the screen gets; the picture source follows (never under a playing playhead). */
export function setScreenNeed(px: number) {
  if (!Number.isFinite(px) || Math.abs(px - screenNeed) <= screenNeed * 0.02) return;
  screenNeed = px;
  applyPicture();
}
let pictureWait: (() => void) | null = null;
function applyPicture() {
  const want = previewSrc(get().geo);
  if (!want || media.screen.src.endsWith(want)) return;
  if (clock.playing) {                        // swapping reloads the picture: wait for the pause
    if (!pictureWait) pictureWait = clock.onState(() => { if (!clock.playing) { pictureWait?.(); pictureWait = null; applyPicture(); } });
    return;
  }
  const t = clock.t;
  media.screen.src = want;
  clock.seek(t);
}

// The preview copy is made in the background on first open; take it up once it lands.
let previewTimer: number | undefined;
function watchPreview(name: string, key: string) {
  clearTimeout(previewTimer);
  previewTimer = window.setTimeout(async () => {
    const s = get();
    if (s.name !== name || !s.spec || geoKey(s.spec) !== key) return;
    try {
      const geo = await api.geometry(name);
      if (get().name !== name || geoKey(get().spec!) !== key) return;
      if (geo.preview) { set({ geo }); applyPicture(); } else watchPreview(name, key);
    } catch { watchPreview(name, key); }
  }, 4000);
}

let waveUrl: string | null = null;
async function loadWave(url: string | null) {
  if (url === waveUrl && get().wave) return;
  waveUrl = url;
  if (!url) return set({ wave: null });
  try {
    const r = await fetch(url);
    if (!r.ok) throw new Error(String(r.status));
    const w = await r.json() as { rate: number; peaks: number[] };
    if (waveUrl === url) set({ wave: { rate: w.rate, peaks: Uint8Array.from(w.peaks) } });
  } catch { if (waveUrl === url) set({ wave: null }); }   // the lane draws its fades without a waveform
}

export async function loadTimeline() {
  const { name, spec, raw } = get();
  if (!name || !spec || !raw) return;
  const mine = session, key = timelineKey(spec);
  try {
    const tl = await api.timeline(name, raw);
    if (mine === session && get().spec && timelineKey(get().spec!) === key) { lastTimelineKey = key; set({ tl }); }
  } catch { /* Range controls provide a retry when the timeline is unavailable. */ }
}

/** Choose a continuous range, or add/remove a complete verse at an edit edge. */
export async function editVerses(start: number, end: number, action?: VerseAction, take = false) {
  const s = get();
  if (!s.spec || !s.raw || !s.name || s.verseBusy) return;
  const mine = session, request = ++verseRequest;
  const identity = JSON.stringify([takeKey(s.spec), s.spec.edit]);
  set({ verseBusy: true, verseError: null });
  try {
    const plan = await api.verseRange(s.name, s.raw, start, end, take);
    if (mine !== session || request !== verseRequest) return;
    const current = get();
    if (!current.spec || JSON.stringify([takeKey(current.spec), current.spec.edit]) !== identity) throw new Error("The edit changed while loading verses. Try the verse action again.");
    const changedTake = plan.anchor !== current.spec.app.ayah;
    mutate((raw) => applyVersePlan(raw, current.spec!, plan, action, take));
    set({ sel: null, tl: { verses: plan.verses, repeats: changedTake ? [] : (current.tl?.repeats ?? []), take: changedTake ? null : (current.tl?.take ?? null) }, ...(changedTake ? { geo: null } : {}) });
    // Save/load the new recording origin immediately; existing footage stays
    // available for extensions on the same take and is marked short in the UI.
    await save();
  } catch (e) {
    if (mine === session && request === verseRequest) set({ verseError: (e as Error).message });
  } finally {
    if (mine === session && request === verseRequest) set({ verseBusy: false });
  }
}

export function changeVerse(action: VerseAction) {
  const { spec, tl, meta } = get();
  if (!spec || !tl || !meta) return;
  const count = meta.surahs.find((s) => s.id === spec.app.surah)?.ayahs ?? 0;
  const next = nextVerseRange(verseRange(spec, tl.verses), action, count);
  if (next) void editVerses(next.start, next.end, action);
}

export async function loadPlate() {
  const { name, spec } = get();
  if (!name || !spec) return;
  const mine = session, look = plateLook(spec);
  try {
    const plate = await api.plate(name, snapshot());
    if (mine !== session || look !== plateLook(get().spec!)) return;
    lastLook = look;
    media.plate.src = plate.url;
    set({ plate });
  } catch (e) {
    if (mine === session) toast("Background: " + (e as Error).message, "error");
  }
}

// -------------------------------------------------------------- selection & keys

export const selKeys = (): E.KeyRef[] => { const s = get().sel; return s?.type === "keys" ? s.items : []; };
export const selectKeys = (items: E.KeyRef[]) => set({ sel: items.length ? { type: "keys", items } : null });
export const select = (sel: Selection) => set({ sel, ...(!sel ? { inspector: null } : {}) });

export function setProp(name: string, v: number, key?: string) {
  if (!Number.isFinite(v)) return;
  mutate((raw, c) => E.setProp(raw, c, name, v, clock.t), key ?? "prop:" + name);
}
export function toggleKey(name: string) {
  let added: E.KeyRef | null = null;
  mutate((raw, c) => { added = E.toggleKey(raw, c, name, clock.t); });
  selectKeys(added ? [added] : []);
  inspectSelection();
}
export function keyCamera() { mutate((raw, c) => E.keyAll(raw, c, ["zoom", "pan_x", "pan_y"], clock.t)); inspect("camera"); }
export function preset(kind: "push" | "pull" | "punch") {
  const geo = get().geo;
  if (!geo) return;
  mutate((raw, c) => E.preset(raw, c, geo, kind, clock.t));
  inspect("camera");
}
export function nudge(frames: number) {
  const items = selKeys();
  if (!items.length) return;
  let moved: E.KeyRef[] | null = null;
  mutate((raw, c) => { moved = E.moveKeys(raw, c, items, frames / (c.fps || 60)); }, "nudge");
  if (moved) { selectKeys(moved); clock.seek((moved as E.KeyRef[])[0].t); inspectSelection(); } else toast("A key is in the way");
}
export function deleteSelection() {
  const s = get().sel;
  if (!s) return;
  clock.pause();
  if (s.type === "keys") mutate((raw) => E.deleteKeys(raw, s.items));
  else if (s.type === "piece") {
    if ((get().raw!.edit || []).length <= 1) return toast("The video needs at least one piece");
    mutate((raw) => { E.deletePiece(raw, s.i); });
  }
  set({ sel: null });
}
export function setEase(ease: Ease) { const items = selKeys(); if (items.length) mutate((raw) => E.setEase(raw, items, ease)); }
export function copy() {
  const clip = E.copyKeys(get().raw!, selKeys());
  if (!clip.length) return toast("Select keys to copy");
  set({ clipboard: clip });
  toast(`Copied ${clip.length} key${clip.length > 1 ? "s" : ""}`);
}
export function paste(at = clock.t) {
  const clip = get().clipboard;
  if (!clip) return;
  let placed: E.KeyRef[] = [];
  mutate((raw, c) => { placed = E.pasteKeys(raw, c, clip, at); });
  selectKeys(placed);
  inspectSelection();
}
export function selectAll() {
  const items: E.KeyRef[] = [];
  for (const [prop, keys] of Object.entries(get().spec?.tracks || {})) for (const k of keys) items.push({ prop, t: k.t });
  selectKeys(items);
  inspectSelection();
}
/** The keys at the playhead, on every property. */
/** How far either side of the playhead its key button reaches: a key just off the playhead still counts. */
export const PLAYHEAD_REACH = E.KEY_REACH;
/** The keys, on every property, within reach of the span a..b (a single time when b is left out). */
export function keysNear(a: number, b = a): E.KeyRef[] {
  const raw = get().raw;
  return raw ? E.keysWithin(raw, Math.min(a, b) - PLAYHEAD_REACH, Math.max(a, b) + PLAYHEAD_REACH) : [];
}
export const keysAtPlayhead = (t = clock.t) => keysNear(t);
/** Whether exactly the keys at the playhead are selected (the toggle is on). */
export function playheadKeysSelected(sel: Selection, t = clock.t): boolean {
  const here = keysAtPlayhead(t);
  return sel?.type === "keys" && here.length > 0 && E.sameKeys(sel.items, here);
}
/** Toggle: select every key at the playhead (within reach), across all properties, or deselect them if they already are. */
export function togglePlayheadKeys() {
  if (playheadKeysSelected(get().sel)) return select(null);
  const items = keysAtPlayhead();
  if (!items.length) return toast("No keys at the playhead");
  selectKeys(items);
  inspectSelection();
}
/** Select every key the playhead has passed over while dragged from a to b. */
export function sweepPlayheadKeys(a: number, b: number) { selectKeys(keysNear(a, b)); }
export function split(t = clock.t) {
  let at: number | null = null;
  mutate((raw, c) => { at = E.splitAt(raw, c, t); });
  if (at == null) toast("Put the playhead inside a piece to split it");
  else { set({ sel: { type: "piece", i: at } }); inspectSelection(); }
}
export function wholeTake() {
  const len = get().geo?.take?.length ?? get().tl?.take ?? Math.max(...get().spec!.edit.map((p) => p.out));
  mutate((raw) => { raw.edit = [{ in: 0, out: +len.toFixed(3) }]; });
  set({ sel: null });
}

// -------------------------------------------------------------- jobs & emulators

let jobsTimer: number | undefined, emusTimer: number | undefined;
const seenDone = new Set<string>();
export async function pollJobs() {
  clearTimeout(jobsTimer);
  try {
    const jobs = await api.jobs();
    set({ jobs });
    for (const j of jobs) {
      if (j.state === "running" || j.state === "queued" || seenDone.has(j.id)) continue;
      seenDone.add(j.id);
      if (!j.ended || Date.now() / 1000 - j.ended > 30) continue;   // old news from before this page loaded
      if (j.state === "done") toast(`${j.title} · ${j.name}: done`, "ok");
      else if (j.state === "error") toast(`${j.title} · ${j.name} failed: ${j.error ?? ""}`.slice(0, 220), "error");
      if (j.kind === "capture" && j.name === get().name && j.state === "done") loadGeometry();
      if (j.kind === "capture" || j.kind === "render") refreshSpecs();
      if (j.kind.startsWith("emu")) pollEmus(true);
      if (j.kind === "apk-build" && j.state === "done") refreshApk();
    }
  } catch { /* the server may be restarting: keep polling */ }
  const active = get().jobs.some((j) => j.state === "running" || j.state === "queued");
  jobsTimer = window.setTimeout(pollJobs, active ? 700 : 3000);
}
export async function pollEmus(fresh = false) {
  clearTimeout(emusTimer);
  try {
    const r = await api.emus(fresh);
    set({ emus: r.emulators, booting: r.booting, emusLoaded: true });
  } catch { /* keep polling */ }
  emusTimer = window.setTimeout(pollEmus, get().panel === "emulators" ? 1500 : 4000);
}
async function job(p: Promise<Job>, what: string) {
  try { const j = await p; toast(`${what}: ${j.state === "queued" ? "queued" : "started"}`); pollJobs(); return j; }
  catch (e) { toast((e as Error).message, "error"); return null; }
}
export async function record(serial: string | null, force: boolean) {
  const { name } = get();
  if (!name || !(await save())) return;
  const j = await job(api.capture(name, { force, serial }), "Recording");
  if (j && get().name === name && get().spec) saveSubmitted(name, get().spec!.app);
  return j;
}

// Recording settings that differ from what the take was recorded with: gold
// dots until the new settings are submitted. Re-checks when jobs land, since
// submitting is what clears them.
const NO_STALE: Set<string> = new Set();
export function useStaleRecordingFields(): Set<string> {
  const spec = useStore((s) => s.spec);
  const take = useStore((s) => s.geo?.take);
  const name = useStore((s) => s.name);
  useStore((s) => s.jobs);
  if (!spec) return NO_STALE;
  return staleRecordingFields(spec.app, recordingReference(take?.app ?? null, loadSubmitted(name)));
}
/** The export settings in force: the saved choice over the server's defaults. */
export function exportOptions(): ExportOptions {
  return { ...get().meta!.export.defaults, ...(get().exportOpts ?? {}) };
}
export function setExport(patch: Partial<ExportOptions>) {
  const next = { ...exportOptions(), ...patch };
  set({ exportOpts: next });
  localStorage.setItem("promo.export", JSON.stringify(next));
}
export async function exportVideo(name = get().name, opts = exportOptions()) {
  if (!name) return;
  if (name === get().name && !(await save())) return;
  return job(api.render(name, opts), `Export ${name}`);
}
export async function deleteExport(name: string, file: ExportFile) {
  const result = await api.removeExport(name, file);
  set((s) => ({
    specs: s.specs.map((v) => {
      const exports = v.name === name ? result.exports : v.exports?.filter((e) => e.file !== file.file);
      return { ...v, exports, video: !!exports?.length, video_mtime: exports?.[0]?.mtime ?? null };
    }),
    jobs: s.jobs.map((j) => j.kind === "render" && j.state === "done" && typeof j.result === "string" && j.result.split("/").pop() === file.file ? { ...j, export_exists: false } : j),
  }));
}
export const cancelJob = (id: string) => api.cancel(id).then(pollJobs, (e) => toast(e.message, "error"));
export async function refreshApk() {
  try {
    const apk_info = await api.apk();
    const meta = get().meta;
    if (meta) set({ meta: { ...meta, apk: apk_info.path, apk_exists: apk_info.exists, apk_info } });
  } catch { /* the next poll heals a missed refresh */ }
}
export const buildApk = () => job(api.buildApk(), "Building the release APK");
export const bootEmulator = (cores: number) => job(api.bootEmu(cores), "Starting an emulator").then(() => pollEmus(true));
export const prepareEmulator = (serial: string) => job(api.prepareEmu(serial), `Preparing ${serial}`);
export const stopEmulator = (serial: string) => api.stopEmu(serial).then(() => { toast(`Stopped ${serial}`); pollEmus(true); }, (e) => toast(e.message, "error"));

// -------------------------------------------------------------- videos

export async function createVideo(title: string, from?: string) {
  const name = videoSlug(title);
  if (!name) throw new Error("Include a letter or number in the title.");
  if (from === get().name && !(await save())) throw new Error("Save the current edit before making a copy.");
  await api.create(name, from, title);
  await refreshSpecs();
  await open(name);
}
export async function renameVideo(from: string, title: string) {
  if (from === get().name) {
    mutate((raw) => { raw.title = title.trim(); });
    if (!(await save())) throw new Error("The title could not be saved. Try again.");
  } else {
    const { raw } = await api.spec(from);
    await api.save(from, JSON.stringify({ ...raw, title: title.trim() }), null);
  }
  await refreshSpecs();
}
export async function deleteVideo(name: string) {
  if (name === get().name && !(await save())) throw new Error("The edit could not be saved. Try again before deleting it.");
  await api.remove(name);
  if (name === get().name) { clearTimeout(saveTimer); clock.pause(); session++; set({ name: null, raw: null, spec: null, geo: null, plate: null, tl: null, wave: null, sel: null, undo: [], redo: [], exact: null }); }
  await refreshSpecs();
  if (!get().name && get().specs[0]) await open(get().specs[0].name);
}

export async function showExact() {
  const { name, geo } = get();
  if (!name || !geo?.clip) return toast("Record a take first");
  clock.pause();
  if (!(await save())) return;
  const url = api.stillUrl(name, clock.t), at = clock.t, body = snapshot();
  const img = new Image();
  img.onload = () => { if (at === clock.t && body === snapshot()) set({ exact: url }); };
  img.onerror = () => toast("The exact frame failed (see the terminal)", "error");
  img.src = url;
}
export const hideExact = () => { if (get().exact) set({ exact: null }); };
export const clampPane = (v: number, lo: number, hi: number) => Math.round(clamp(v, lo, hi));
