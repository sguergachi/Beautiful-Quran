import json
import os
import shutil
import tempfile
import unittest

import mcp
import spec as S
import spec_store


class McpTest(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.mkdtemp()
        self.old = S.SPECS, spec_store.HISTORY
        S.SPECS, spec_store.HISTORY = self.dir, os.path.join(self.dir, "history")
        spec_store.create("v", {"title": "v", "phone": {"height": 0.8}})

    def tearDown(self):
        S.SPECS, spec_store.HISTORY = self.old
        shutil.rmtree(self.dir)

    def test_edit_is_saved_kept_and_announced(self):
        raw, rev = mcp.edit("v", [{"op": "set", "path": "phone.height", "value": 0.7},
                                  {"op": "key", "prop": "zoom", "t": 2.0, "v": 1.5, "ease": "linear"},
                                  {"op": "key", "prop": "zoom", "t": 2.001, "v": 1.8}], "tighter")
        self.assertEqual(raw["tracks"]["zoom"], [{"t": 2.001, "v": 1.8, "ease": "linear"}])
        self.assertEqual(spec_store.read("v")[1], rev)
        self.assertEqual(mcp.live({"tab": "a", "name": "v", "t": 3.5}), {"rev": rev, "by": "agent", "note": "tighter"})
        self.assertEqual(mcp.open_editors()[0]["playhead"], 3.5)
        self.assertIn("replaced", [v["reason"] for v in spec_store.history("v")])
        spec_store.write("v", {"title": "mine"})
        self.assertIsNone(mcp.live({"tab": "a", "name": "v"})["by"])

    def test_a_bad_operation_writes_nothing(self):
        before = spec_store.current_revision("v")
        for bad in ({"op": "set", "path": "phone.heigth", "value": 1}, {"op": "set", "path": "nope", "value": 1},
                    {"op": "set", "path": "background.id", "value": "nope"}, {"op": "key", "prop": "zoom", "t": 0, "v": -1},
                    {"op": "remove_key", "prop": "zoom", "t": 9}):
            with self.assertRaises(ValueError, msg=bad):
                mcp.edit("v", [{"op": "set", "path": "title", "value": "x"}, bad], "n")
        self.assertEqual(spec_store.current_revision("v"), before)

    def test_protocol(self):
        hello = mcp.rpc(None, {"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {}})
        self.assertIn("tools", hello["result"]["capabilities"])
        self.assertIsNone(mcp.rpc(None, {"jsonrpc": "2.0", "method": "notifications/initialized"}))
        tools = mcp.rpc(None, {"jsonrpc": "2.0", "id": 2, "method": "tools/list"})["result"]["tools"]
        self.assertIn("edit_video", [t["name"] for t in tools])
        json.dumps(tools)


if __name__ == "__main__":
    unittest.main()
