# Pass 46 changelog


- Added the audit and its tests to CI. CI treats the expected collision exit code as a documented rejection result.


- ZIP integrity: PASS; main class exists; 336 class files; bytecode major range 52–60.
- No source code is embedded.
- `/aim` collides with NEXUS Aim Trainer; `/pvp` collides with NEXUS Practice.
- Empty setup values remain in the bundled config, including FFA spawn and BedWars arena definitions.
- Decision: do not install beside NEXUS plugins.

## Validation boundary

The audit is static metadata inspection only. It does not decompile or execute untrusted bytecode, establish Paper API compatibility, or prove game behavior. Maven compilation and live Paper testing remain unverified in this environment.
