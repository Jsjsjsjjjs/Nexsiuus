#!/usr/bin/env python3
"""Static/configuration regression tests for selectable, isolated FFA rulesets."""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
SOURCE = (ROOT / 'ffa/src/main/java/dev/nexus/ffa/Ffa.java').read_text(encoding='utf-8')
CONFIGS = [ROOT / 'ffa/src/main/resources/config.yml', ROOT / 'single-server/configs/NexusFFA/config.yml']
errors = []
required_modes = {'sword', 'uhc', 'mace'}
for path in CONFIGS:
    content = path.read_text(encoding='utf-8')
    if 'default-mode: sword' not in content:
        errors.append(f'{path}: default-mode missing')
    for mode in required_modes:
        if not re.search(rf'^  {mode}:\s*$', content, re.M):
            errors.append(f'{path}: missing modes.{mode}')
        if f'modes:\n' not in content:
            errors.append(f'{path}: modes section missing')
checks = {
    'per-player mode selection': 'modeByPlayer' in SOURCE and 'case "mode"' in SOURCE,
    'mode persistence': 'players." + p.getUniqueId() + ".mode' in SOURCE,
    'mode-specific kit lookup': 'modes." + mode + ".kit' in SOURCE,
    'cross-mode PvP isolation': '!modeKey(killer.getUniqueId()).equals(modeKey(p.getUniqueId()))' in SOURCE,
    'mode reset/reapply on respawn': 'giveKit(p);' in SOURCE and 'modeKey(p.getUniqueId());' in SOURCE,
}
for name, ok in checks.items():
    if not ok:
        errors.append(f'code check failed: {name}')
if errors:
    print('FFA mode tests: FAIL')
    for error in errors:
        print(' -', error)
    sys.exit(1)
print(f'FFA mode tests: PASS ({len(required_modes)} configured modes, {len(checks)} code checks, 2 configs)')
