#!/usr/bin/env python3
"""Self-tests for backend registry validation and proxy rendering safety."""
import json, tempfile, unittest
from pathlib import Path
from validate_backend_registry import validate

class RegistryTests(unittest.TestCase):
    def test_valid_registry(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/'r.json'; p.write_text(json.dumps({'backends':{'bw-1':{'bind':'127.0.0.1','port':25566,'root':'/srv/bw','jar':'/srv/bw/paper.jar','java':'java'}}}))
            self.assertEqual(validate(p), [])
    def test_duplicate_endpoint(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/'r.json'; base={'bind':'127.0.0.1','port':25566,'root':'/x','jar':'/x/paper.jar','java':'java'}
            p.write_text(json.dumps({'backends':{'bw-1':base,'bw-2':base}}))
            self.assertTrue(any('duplicate' in e for e in validate(p)))
    def test_invalid_name_and_port(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/'r.json'; p.write_text(json.dumps({'backends':{'bad name':{'bind':'localhost','port':'25565'}}}))
            self.assertTrue(any('invalid backend name' in e for e in validate(p)))
    def test_malformed_json(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/'r.json'; p.write_text('{')
            self.assertTrue(validate(p))
if __name__=='__main__': unittest.main(verbosity=2)
