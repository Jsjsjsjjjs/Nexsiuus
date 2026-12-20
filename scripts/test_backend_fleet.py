#!/usr/bin/env python3
"""Unit tests for deterministic and safe fleet selection/preflight."""
import json, tempfile, unittest
from pathlib import Path
from backend_fleet import read_registry, select

class FleetTests(unittest.TestCase):
    def test_prefix_selection_is_sorted(self):
        d={'backends':{'bw-2':{},'mg-1':{},'bw-1':{}}}
        self.assertEqual(select(d, 'bw-'), ['bw-1','bw-2'])
    def test_empty_prefix_selection(self):
        self.assertEqual(select({'backends':{'ffa-1':{}}}, 'bw-'), [])
    def test_registry_shape_rejected(self):
        with tempfile.TemporaryDirectory() as td:
            p=Path(td)/'r.json'; p.write_text('{"servers":{}}')
            with self.assertRaises(ValueError): read_registry(p)
    def test_registry_json_read(self):
        with tempfile.TemporaryDirectory() as td:
            p=Path(td)/'r.json'; p.write_text(json.dumps({'backends':{'bw-1':{}}}))
            self.assertIn('bw-1', read_registry(p)['backends'])
if __name__ == '__main__': unittest.main(verbosity=2)
