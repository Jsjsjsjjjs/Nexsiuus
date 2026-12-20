
## Reviewed artifact

- Inspected JAR integrity, `plugin.yml`, `config.yml`, class inventory, public manager signatures and Java class-file format.
- Confirmed declared commands `/aim`, `/pvp`, `/mini`, `/bedwars` and `/bw` alias.

## Integration decision

Do not install the supplied JAR alongside NEXUS modules. It has command collisions on
`/aim` and `/pvp`, and would duplicate the game listeners/features already owned by
NEXUS. It also does not integrate with NEXUS's runtime map registry and its sample
configuration leaves the FFA, minigame and BedWars locations unconfigured.

The current NEXUS modules remain the better integration base: FFA has verified map
registry discovery and rotation; Minigames supports Spleef and TNT Run with the NEXUS
map-template workflow; BedWars is integrated with the NEXUS map registry/reset flow;
and Aim Trainer has five modes plus booth/NPC/menu and personal-best handling. The
future source-level feature work, but its binary-only form is not a safe replacement.

## Implemented

- Added `scripts/audit_external_plugin.py` for JAR integrity, descriptor, class-file
  major version, command and alias collision checks.
- Added `scripts/test_external_plugin_audit.py` with parser tests.
  explicit runtime-testing limitations.
- Added the audit tests to CI; the expected collision result is treated as a successful
  review finding, not as a clean-install pass.
- Kept the vendor JAR out of the standard eight-plugin deployment bundle.

## Validation

- External plugin audit tests: 4/4 PASS.
- External plugin audit: correctly reports `/aim` and `/pvp` collisions; exits 1 by
  design to indicate the candidate must not be installed alongside NEXUS.
- Single-server validator: PASS.
- Phase 0 structural audit: 26/26 PASS.
- Maven build and live Paper test: NOT RUN in this environment.
