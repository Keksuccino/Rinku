# Repository Guidelines

## Project Structure & Module Organization
- This workspace is giving you access to multiple "Rinku" branches/workspaces, which is a Minecraft Java mod. It uses the MultiLoader layout with shared logic under `common` and loader-specific wrappers under `fabric`, and `forge` or `neoforge` depending on the Minecraft version.
- Place shared Java sources in `common/src/main/java` and assets such as menu JSON, translations, or textures in `common/src/main/resources` so they ship with every loader build.
- Loader-only hooks belong inside each module's `src/main/java` tree; keep local run directories like `run_client` and `run_server` for iterative testing but never depend on them for assets.
- Rinku's Gradle projects have an unconventional handling of the `version` variable. In Rinku's Gradle projects, this variable is always `1.0.0`, which is intentional and should NEVER be changed.
  - The actual mod version is instead defined in `mod_version`.
  - It is also intentional that some stuff in the project uses the `version` variable.

## Sub-Workspaces
- This primary workspace here is the so-called "agent root", but it only exists as an access point to all sub-workspaces/secondary workspaces you also have access to.
- This workspace gives you access to the actual Rinku source workspaces for multiple branches/Minecraft versions.
- The folder name of these should always be something like `rinku-0.0.0`, with the `0.0.0` replaced with the Minecraft version the workspace is targeting.
- You should avoid writing permanent data to this "root" workspace here. Temporary working data is okay, but clear it up at the end, since your actual work targets will always be the sub-workspaces, where you should actually make changes to/write to.

## Publish to Maven
- Every time you publish a version to Modrinth or CurseForge, also upload the same build to Maven (`https://keksuccino.github.io/maven/`, hosted in the `Keksuccino/keksuccino.github.io` GitHub repository).
- Run `python3 publish_to_maven.py` in the sub-workspace right after the Modrinth/CurseForge upload, without rebuilding or changing the version in between. Do not use Gradle's `publish` tasks.
- The script has no dry run and does not ask for confirmation. It directly commits and pushes to the live Maven repository.
- The script takes the version from `gradle.properties` and the JARs from `<loader>/build/libs`, but does not check if they belong together. Before running it, make sure the main JARs are byte-identical to the uploaded ones in `build/mod-upload`, and that the sources JARs come from the same build.
- Artifacts use the coordinates `de.keksuccino:rinku-<loader>:<mod_version>-<minecraft_version>`, with `minecraft_version` exactly as in `gradle.properties` (e.g. `26.2`, not `26.2.0`).
- Every artifact needs its main JAR, sources JAR, `.pom`, and `.module` file. The `.pom` and `.module` files should never list any dependencies.
- Only upload versions that are released on Modrinth or CurseForge, and never overwrite a version that is already on Maven.
- To upload an older version, export its release commit to a temporary folder with `git archive`, build it there, replace the built main JARs with the released ones from `build/mod-upload` if they differ, and run the exported script.
- After uploading, wait for the GitHub Pages deployment to finish and check that all files are downloadable for every loader.
- Update the version in the Maven examples of the sub-workspace's `README.md`.
