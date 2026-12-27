# Gemini agent entry point

Before planning or editing this repository, read [AGENTS.md](AGENTS.md) and [docs/PROJECT_MAP.md](docs/PROJECT_MAP.md).

- `AGENTS.md` is the single source of truth for engineering rules, compatibility constraints, validation and integration requirements.
- `docs/PROJECT_MAP.md` documents the actual Android production wiring, ownership boundaries, separate Cloudflare Worker status and known architecture debt.
- Do not create a new file or service until you have searched for an existing owner and traced how the feature reaches production code.
- Keep changes small, preserve persisted identifiers, add regression tests and report exactly which commands/checks passed.
- If a requested change conflicts with a compatibility invariant, stop and propose a migration rather than silently renaming it.
