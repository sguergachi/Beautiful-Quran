"""Agents in the studio: an MCP server, and what it shares with the open editor.

The studio answers MCP (streamable HTTP, JSON replies only) at /mcp, so any
agent that can reach the editor can work on the same videos. Edits go through
spec_store like the editor's own: validated, atomic, the replaced version kept
in the history. The editor asks /api/live every second: it reports what the
user is looking at (agents read it with studio_state) and learns when an agent
changed the open video, which it then takes up as an ordinary undo step.
"""
import base64
import copy
import io
import json
import math
import threading
import time

import emus
import library
import phone as phone_mod
import spec as S
import spec_store

PRESENCE_S = 5          # an editor that has been quiet this long is not "open"
PROTOCOL = "2025-06-18"

_lock = threading.Lock()
_presence = {}          # editor tab id -> what it last reported
_writes = {}            # video name -> the last change an agent made to it


def live(body):
    """One editor heartbeat: record what it shows, answer with the open video's revision."""
    tab, name = str(body.get("tab") or "?")[:40], body.get("name")
    now = time.time()
    with _lock:
        _presence[tab] = {"name": name, "playhead": body.get("t"), "selection": body.get("sel"),
                          "playing": bool(body.get("playing")), "unsaved": bool(body.get("dirty")),
                          "visible": bool(body.get("visible", True)), "at": now}
        for k in [k for k, v in _presence.items() if now - v["at"] > 60]:
            del _presence[k]
    if not name:
        return {"rev": None, "by": None, "note": None}
    rev = spec_store.current_revision(name)
    w = written_by_agent(name, rev)
    return {"rev": rev, "by": "agent" if w else None, "note": w and w["note"]}


def written_by_agent(name, rev):
    """The agent's change that produced revision `rev` of `name`, or None."""
    with _lock:
        w = _writes.get(name)
        return w if w and w["rev"] == rev else None


def open_editors():
    """What the user's open editor tabs show, visible ones first."""
    now = time.time()
    with _lock:
        tabs = [dict(v) for v in _presence.values() if now - v["at"] <= PRESENCE_S]
    tabs.sort(key=lambda v: (not v["visible"], -v["at"]))
    for v in tabs:
        del v["at"]
    return tabs


# ---------------------------------------------------------------- edits

def _walk(raw, path):
    """(container, last key) for a dotted path, making missing objects."""
    parts = path.split(".")
    top = parts[0]
    if top not in S.DEFAULTS:
        raise ValueError(f"unknown field {top!r}; the fields are {', '.join(S.DEFAULTS)}")
    known = S.DEFAULTS[top]
    if len(parts) > 1 and isinstance(known, dict) and top != "tracks" and parts[1] not in known \
            and f"{top}.{parts[1]}" != "background.offset":
        raise ValueError(f"unknown field {top}.{parts[1]!r}; {top} has {', '.join(known)}")
    node = raw
    for part in parts[:-1]:
        if isinstance(node, list):
            node = node[int(part)]
        else:
            node = node.setdefault(part, {})
        if not isinstance(node, (dict, list)):
            raise ValueError(f"{path}: {part} is not an object or a list")
    last = parts[-1]
    return node, int(last) if isinstance(node, list) else last


def apply_ops(raw, ops):
    """A copy of `raw` with the edit operations applied, in order."""
    raw = copy.deepcopy(raw)
    resolved = S.resolve(raw)
    raw.setdefault("edit", copy.deepcopy(resolved["edit"]))
    for op in ops:
        kind = op.get("op")
        if kind == "set":
            node, key = _walk(raw, op["path"])
            node[key] = op["value"]
        elif kind == "remove":
            node, key = _walk(raw, op["path"])
            if isinstance(node, list):
                del node[key]
            else:
                node.pop(key, None)
        elif kind in ("key", "remove_key"):
            prop, t = op["prop"], op["t"]
            if prop not in S.PROPS:
                raise ValueError(f"unknown property {prop!r}; the properties are {', '.join(S.PROPS)}")
            if isinstance(t, bool) or not isinstance(t, (int, float)) or not math.isfinite(t):
                raise ValueError("t must be a number of seconds")
            keys = raw.setdefault("tracks", {}).get(prop, [])
            near = 0.5 / resolved["fps"]                    # the same frame is the same key
            old = next((k for k in keys if abs(k["t"] - t) <= near), None)
            keys = [k for k in keys if k is not old]
            if kind == "key":
                new = {"t": round(float(t), 3), "v": op["v"]}
                ease = op.get("ease") or (old or {}).get("ease")
                if ease:
                    new["ease"] = ease
                keys.append(new)
            elif old is None:
                raise ValueError(f"{prop} has no key at {t} s")
            if keys:
                raw["tracks"][prop] = sorted(keys, key=lambda k: k["t"])
            else:
                raw["tracks"].pop(prop, None)
        else:
            raise ValueError(f"unknown op {kind!r}: use set, remove, key or remove_key")
    s = S.resolve(raw)                                       # raises on anything invalid
    if s["background"]["id"] not in library.catalog():
        raise ValueError(f"unknown background {s['background']['id']!r}")
    return raw


def edit(name, ops, note):
    """Apply `ops` to the video as it is now; nothing is written unless all of them work."""
    with spec_store.LOCK:
        raw, rev = spec_store.read(name)
        new = apply_ops(raw, ops)
        new_rev = spec_store.write(name, new, expect=rev, reason="agent")
        with _lock:
            _writes[name] = {"rev": new_rev, "note": str(note or "edited this video")[:160], "at": time.time()}
    return new, new_rev


# ---------------------------------------------------------------- tools

def _obj(props, required=()):
    return {"type": "object", "properties": props, "required": list(required), "additionalProperties": False}


NAME_ARG = {"name": {"type": "string", "description": "the video's name, from studio_state"}}

TOOLS = [
    ("studio_state", "Start here: every video, what the user's open editor shows right now "
     "(video, playhead seconds, selection), emulators and running jobs.", _obj({})),
    ("get_schema", "What a video may hold: animatable properties and their ranges, eases, reciters, "
     "themes, layouts, views, backgrounds, phone colours and defaults.", _obj({})),
    ("get_video", "A video's spec as saved, its length, take status and verse times.", _obj(NAME_ARG, ["name"])),
    ("edit_video", "Change a video. The user sees it in their editor within a second and can undo it. "
     "Operations apply in order, all or nothing. ops: {op:'set', path:'app.theme', value} | "
     "{op:'remove', path} | {op:'key', prop:'zoom', t:2.5, v:1.8, ease:'inOutCubic'} (adds or moves the "
     "value of the key on that frame) | {op:'remove_key', prop, t}. Paths are dotted, list items by "
     "index ('edit.0.out'). A property with keys ignores its static value in props.",
     _obj({**NAME_ARG, "ops": {"type": "array", "items": {"type": "object"}, "minItems": 1},
           "note": {"type": "string", "description": "shown to the user, e.g. 'slowed the opening zoom'"}},
          ["name", "ops", "note"])),
    ("see_frame", "The exact exported picture at a time, as an image. Look before and after visual edits.",
     _obj({**NAME_ARG, "t": {"type": "number", "description": "video seconds"}}, ["name", "t"])),
    ("new_video", "Create a video, optionally as a copy of another.",
     _obj({**NAME_ARG, "title": {"type": "string"}, "copy_of": {"type": "string"}}, ["name", "title"])),
    ("record_take", "Record the app (takes minutes; starts an emulator and installs the app if needed). "
     "Only when the video has no take or the user asked.", _obj(NAME_ARG, ["name"])),
    ("export_video", "Render the video file (takes minutes). Only when the user asked.", _obj(NAME_ARG, ["name"])),
    ("job_status", "A recording or export's progress.", _obj({"id": {"type": "string"}}, ["id"])),
]


def _video(studio, name):
    raw, rev = spec_store.read(name)
    status = studio.spec_status(name)
    try:
        times = studio.editor_timeline(S.load(name))
    except Exception as e:
        times = {"error": str(e)}
    return {"name": name, "rev": rev, "spec": raw, "duration": status.get("duration"),
            "take": status.get("take"), "take_short": status.get("take_short"), "timeline": times}


def _still(name, t):
    import compose
    from PIL import Image
    s = S.load(name)
    t = min(max(0.0, float(t)), max(0.0, s["duration"] - 1 / s["fps"]))
    buf = io.BytesIO()
    Image.fromarray(compose.still(s, t, 0.5)).save(buf, "JPEG", quality=85)
    return [{"type": "image", "data": base64.b64encode(buf.getvalue()).decode(), "mimeType": "image/jpeg"}]


def call(studio, tool, a):
    """Run one tool; returns MCP content."""
    if "name" in a:
        studio.spec_path(a["name"])                          # refuses path tricks
    if tool == "see_frame":
        return _still(a["name"], a["t"])
    if tool == "studio_state":
        videos = []
        for f in sorted(studio.os.listdir(S.SPECS)):
            if f.endswith(".json"):
                s = studio.spec_status(f[:-5])
                videos.append({k: s.get(k) for k in ("name", "title", "duration", "take", "take_short", "error")})
        out = {"editors": open_editors(), "videos": videos,
               "emulators": studio.emulator_list()["emulators"],
               "jobs": [{k: j[k] for k in ("id", "kind", "name", "state", "msg")}
                        for j in studio.JOBS.list() if j["state"] in ("queued", "running")]}
    elif tool == "get_schema":
        out = {"props": S.PROPS, "eases": S.EASES, "aspects": S.ASPECTS, "reciters": list(S.RECITERS),
               "themes": list(S.THEMES), "layouts": S.LAYOUTS, "views": S.VIEWS, "defaults": S.DEFAULTS,
               "phone_colors": sorted(phone_mod.COLORS) + ["auto"],
               "backgrounds": {k: v.get("label", v["title"]) for k, v in library.catalog().items()}}
    elif tool == "get_video":
        out = _video(studio, a["name"])
    elif tool == "edit_video":
        raw, rev = edit(a["name"], a["ops"], a.get("note"))
        out = {"ok": True, "rev": rev, "duration": S.resolve(raw)["duration"], "spec": raw}
    elif tool == "new_video":
        raw = spec_store.read(a["copy_of"])[0] if a.get("copy_of") else {}
        spec_store.create(a["name"], {**raw, "title": a["title"]})
        out = {"ok": True, "name": a["name"]}
    elif tool in ("record_take", "export_video"):
        j = studio.start_capture(a["name"], {}) if tool == "record_take" else studio.start_render(a["name"], {})
        out = {"id": j["id"], "state": j["state"]}
    elif tool == "job_status":
        j = studio.JOBS.get(a["id"])
        if not j:
            raise ValueError("no such job")
        out = {k: j.get(k) for k in ("id", "kind", "name", "state", "progress", "msg", "error", "result")}
    else:
        raise ValueError(f"unknown tool {tool!r}")
    return [{"type": "text", "text": json.dumps(out, ensure_ascii=False, default=str)}]


def rpc(studio, message):
    """Answer one JSON-RPC message; None for a notification or a reply."""
    if not isinstance(message, dict):
        return {"jsonrpc": "2.0", "id": None, "error": {"code": -32600, "message": "not a request"}}
    method, mid, params = message.get("method"), message.get("id"), message.get("params") or {}
    if mid is None or method is None:
        return None
    reply = lambda **kw: {"jsonrpc": "2.0", "id": mid, **kw}
    if method == "initialize":
        return reply(result={
            "protocolVersion": params.get("protocolVersion") or PROTOCOL, "capabilities": {"tools": {}},
            "serverInfo": {"name": "promo-studio", "version": "1"},
            "instructions": "Beautiful Quran's promo video editor, shared live with the user. Call studio_state "
                            "first to see what they are looking at. Keep edits small and describe each in `note`."})
    if method == "ping":
        return reply(result={})
    if method == "tools/list":
        return reply(result={"tools": [{"name": n, "description": d, "inputSchema": s} for n, d, s in TOOLS]})
    if method == "tools/call":
        try:
            return reply(result={"content": call(studio, params.get("name"), params.get("arguments") or {})})
        except Exception as e:                               # the agent reads it and can correct itself
            text = f"missing argument {e}" if isinstance(e, KeyError) else str(e) or e.__class__.__name__
            return reply(result={"content": [{"type": "text", "text": text}], "isError": True})
    return reply(error={"code": -32601, "message": f"no method {method}"})
