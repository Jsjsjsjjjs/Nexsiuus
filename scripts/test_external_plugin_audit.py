import tempfile
import unittest
import zipfile
from pathlib import Path

from audit_external_plugin import commands_from_yaml


class ExternalPluginAuditTests(unittest.TestCase):
    def test_extracts_command_keys(self):
        text = "name: Demo\ncommands:\n  aim:\n    description: Aim\n  pvp:\n    aliases: [fight]\npermissions:\n  demo.admin:\n    default: op\n"
        self.assertEqual(commands_from_yaml(text), {"aim", "pvp", "fight"})

    def test_extracts_inline_aliases(self):
        text = "commands:\n  bedwars:\n    aliases: [bw, bed-war]\n"
        self.assertEqual(commands_from_yaml(text), {"bedwars", "bw", "bed-war"})

    def test_ignores_commands_in_other_sections(self):
        text = "permissions:\n  admin:\n    default: op\ncommands:\n  arena-join:\n    description: Join\n"
        self.assertEqual(commands_from_yaml(text), {"arena-join"})

    def test_ignores_comments_and_blank_lines(self):
        text = "commands:\n  # comment\n\n  test:\n    description: Test\n"
        self.assertEqual(commands_from_yaml(text), {"test"})


if __name__ == "__main__":
    unittest.main()
