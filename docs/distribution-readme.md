# Maze Pathfinding Visualizer — candidate distribution

Requires **JDK 21+**. Unzip the package, open a terminal in its directory, and run:

```sh
java -jar maze-visualizer.jar
```

The desktop application needs a graphical display. It includes two editable
weighted-grid views, four algorithms, shared playback controls, seeded generation,
saved history, configurable batches, random seeds, grouped statistics and CSV
export. See `docs/batch-experiments.md` for the experiment workflow. The core implementation is complete; member
reviews and native desktop acceptance determine final course-submission sign-off.

Choose two different algorithms and Compare, then Play/Pause, Step or Show result.
Give a computed comparison a name and Save comparison. In Saved comparisons,
Load selected restores the stored paths and metrics; Rerun selected computes new
traces and permits a new save without changing the original record.

## Headless checks and database location

```sh
java -Djava.awt.headless=true -jar maze-visualizer.jar --demo
java -Djava.awt.headless=true -jar maze-visualizer.jar --experiments-demo data/experiments.db
```

On Windows PowerShell, quote `'-Djava.awt.headless=true'`. The experiment demo
creates the specified directory and SQLite schema on first use. Relative paths
are relative to the terminal's current directory. Each invocation adds two
comparison records and keeps earlier history; the 12-row batch is session-only.
The desktop app opens `data/maze-history.db` by default and initializes its schema
in the background. Save is explicit. To select another file, launch
`java -jar maze-visualizer.jar --database data/my-history.db`. The history tab
shows the absolute location; use the same path after restarting.

The JAR contains the SQLite JDBC driver and schema, so running it needs no
dependency download. Native SQLite libraries are extracted by the driver to the
system temporary directory; that directory must be writable.

## Rebuild the supplied source

Extract `source.zip` into an empty folder and enter that folder. Install JDK 21+
and set `JAVA_HOME` to it; the first Maven Wrapper build needs network access.
No IDE configuration or Git checkout is needed for this rebuild.

macOS/Linux:

```sh
sh ./mvnw -B -ntp clean verify
java -jar target/maze-visualizer.jar
```

Windows PowerShell:

```powershell
.\mvnw.cmd -B -ntp clean verify
java -jar target\maze-visualizer.jar
```

## Contents and evidence

- `maze-visualizer.jar`: application and runtime dependencies.
- `source.zip`: tracked source at the commit in `release.properties`; the ZIP
  comment contains that same full commit ID.
- `release.properties`: revision, build environment, automated results, and
  explicitly pending manual GUI/team checks.
- `validation/`: build logs, JUnit XML/text reports, algorithm/integration
  checks, real JVM restart checks, and an extracted-source rebuild and headless
  launch. These are automated evidence, not a teammate's manual GUI sign-off.
- `validation/ui-rendered/`: comparison, history, batch and maximum-grid views
  rendered from the actual Swing components during tests; not native screenshots.
- `validation/batch/`: raw and summarized CSVs from 36 generated maps / 144 searches;
  the settings and checks are recorded in `validation/batch.log`.
- `docs/`: proposal, module handoffs, release checklist and contribution evidence.
- `SHA256SUMS`: SHA-256 of each other included file. On macOS run
  `shasum -a 256 -c SHA256SUMS`; on Linux run `sha256sum -c SHA256SUMS`.
  The adjacent `.zip.sha256` verifies the outer download. PowerShell users can
  compare `Get-FileHash PACKAGE.zip -Algorithm SHA256` with that file.

Tested automated environments are recorded per package. CI uses Linux with
Java 21 and 25. Windows commands are supplied but Windows execution and desktop
interaction require a member's verification. See `docs/release-checklist.md`
for the remaining acceptance steps, `docs/contributions.md` for ownership and
`docs/presentation.md` for the prepared demo and presentation script.

Dependencies and references are documented in the source README and `pom.xml`;
the source Maven Wrapper and bundled SQLite driver retain their license files.
