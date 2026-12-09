# New: Sim-U-Kraft (NSUK) — Agent Guidelines

## Repository Scope

- **Repository**: `SAO-Server/New-Sim-U-Kraft` (`mod_id = simukraft`, Minecraft `1.20.1`, Forge `47.4.4`, `GPL-3.0-only`).
- **Role**: City-building and NPC simulation mod maintained under the `SAO-Server` workspace.

## Branch & Release Workflow

- **Default development branch**: `dev`. Create short-lived task branches from `origin/dev` (for example `feat/...` or `fix/...`), verify locally and via CI, and merge back into `dev` via pull request using Conventional Commits.
- **Release branch**: `main` is protected for releases. Never push directly to `main`, never force-push, and never bypass CI or tag validation.
- **Release process**: Follow [CONTRIBUTING.md](CONTRIBUTING.md) (`dev` -> `main` -> annotated `v<mod_version>` tag matching `gradle.properties` -> `.github/workflows/release.yml`).

## Toolchain & Verification

- **Toolchain**: Java `17.0.21` configured in [mise.toml](mise.toml), using the bundled Gradle Wrapper (`./gradlew` / `gradlew.bat`).
- **Primary check**: Run `mise install` and `mise run check` at the repository root before committing or opening a PR (`mise run test`, `mise run build`, `mise run client`, `mise run server` are also available).
- **CI**: [Forge CI](.github/workflows/ci.yml) triggers on `pull_request` and `push` to both `dev` and `main`, executing `mise run check`.

## Development & Safety Rules

- Do not commit secrets, personal data, world saves, logs, caches, `run-data/logs/`, `run-data/local/`, or `mise.local.toml`.
- Keep line endings consistent with `.editorconfig` (UTF-8, LF, final newline) and `.gitattributes` (LF for `src/generated/**`).
- Test simulation and compatibility changes on isolated worlds; verify NPC hiring, job assignment, storage, and save/load recovery.
- **Docs**: [README.md](README.md), [CONTRIBUTING.md](CONTRIBUTING.md), [docs/job-framework.md](docs/job-framework.md), [docs/new-city-onboarding.md](docs/new-city-onboarding.md).
