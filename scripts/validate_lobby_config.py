#!/usr/bin/env python3
"""Validate configured lobby NPC/menu references and command targets without a server."""
from pathlib import Path
import re
import sys

try:
    import yaml
except ImportError:
    print('BLOCK: PyYAML is required (python -m pip install pyyaml).')
    sys.exit(2)

ROOT = Path(__file__).resolve().parents[1]
config_path = ROOT / 'lobby/src/main/resources/config.yml'
config = yaml.safe_load(config_path.read_text(encoding='utf-8')) or {}
errors = []
menus = config.get('menus') or {}
destinations = (config.get('single-server') or {}).get('destinations') or {}

for world, npcs in (((config.get('single-server') or {}).get('automation') or {}).get('npcs') or {}).items():
    for npc_id, entry in (npcs or {}).items():
        action = str((entry or {}).get('action') or f"menu:{(entry or {}).get('menu', 'main')}")
        if action.startswith('menu:') and action[5:] not in menus:
            errors.append(f'NPC {world}/{npc_id}: unknown menu {action[5:]}')
        elif action.startswith('route:') and action[6:] not in destinations:
            errors.append(f'NPC {world}/{npc_id}: unknown route {action[6:]}')
        elif not (action.startswith(('menu:', 'route:', 'command:', 'connect:'))):
            errors.append(f'NPC {world}/{npc_id}: unsupported action {action}')

for menu_id, menu in menus.items():
    for item_id, item in ((menu or {}).get('items') or {}).items():
        action = str((item or {}).get('action') or '')
        if action.startswith('menu:') and action[5:] not in menus:
            errors.append(f'Menu {menu_id}/{item_id}: unknown menu {action[5:]}')
        elif action.startswith('route:') and action[6:] not in destinations:
            errors.append(f'Menu {menu_id}/{item_id}: unknown route {action[6:]}')
        elif action.startswith('command:'):
            command = action[8:].strip().split()[0].lstrip('/') if action[8:].strip() else ''
            found = False
            for plugin_yml in ROOT.glob('*/src/main/resources/plugin.yml'):
                text = plugin_yml.read_text(encoding='utf-8')
                if re.search(rf'^  {re.escape(command)}:\s*$', text, re.M):
                    found = True
                    break
            if not found:
                errors.append(f'Menu {menu_id}/{item_id}: command /{command} is not declared in any plugin.yml')

if errors:
    for error in errors:
        print('BLOCK:', error)
    print(f'Lobby config validation failed: {len(errors)} issue(s).')
    sys.exit(1)

print(f'PASS: {len(menus)} menus, all NPC references, all route destinations and menu command targets validated.')
