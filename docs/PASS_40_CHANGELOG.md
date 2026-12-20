# Pass 40 — Backend registry and proxy safety

## Implemented
- Added `scripts/validate_backend_registry.py` to validate registry shape, backend identifiers, IP bind addresses, TCP port ranges, duplicate endpoints, and required process paths/commands.
- Hardened `scripts/render_proxy_registration.py` to validate before rendering, emit only running/starting backends by default, quote YAML scalars, and write atomically.
- Added four focused self-tests covering valid entries, duplicate endpoints, invalid identifiers, and malformed JSON.
- Added the self-tests to GitHub Actions CI.

## Operator workflow
1. Provision backend directories and registry entries using the existing provisioning tools.
2. Start the intended backends using the backend manager.
3. Run `python scripts/validate_backend_registry.py --registry runtime/backends.json`.
4. Run `python scripts/render_proxy_registration.py --registry runtime/backends.json`.
5. Review and merge the generated `servers:` entries into BungeeCord `config.yml`; this tool does not modify a live proxy.

## Limitations
- The registry describes backend processes on a host; it does not provide matchmaking or multi-arena gameplay by itself.
- Proxy configuration still requires operator review/reload and reachable network bindings.
- No live BungeeCord/Paper environment was available for integration testing.
- Maven compilation remains unverified in this environment.
