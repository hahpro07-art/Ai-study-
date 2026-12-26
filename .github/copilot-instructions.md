# GitHub Copilot instructions

Read the repository-wide [AGENTS.md](../AGENTS.md) and the current [project map](../docs/PROJECT_MAP.md) before making changes.

`AGENTS.md` is canonical. Do not duplicate its rules here. In particular:
- Search for existing feature owners before adding files or services.
- Trace UI → ViewModel → domain/data → persistence/network → observable UI state.
- Preserve Room/DataStore/Firebase/WorkManager/backup/update/signing identifiers.
- Do not assume the Cloudflare Worker is connected to Android production paths.
- Add tests and verify wiring for every new source file.
- Refactor incrementally behind compatible facades; never combine broad moves with behavior or schema changes.
