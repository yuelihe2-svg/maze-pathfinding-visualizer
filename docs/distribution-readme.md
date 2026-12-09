# Maze Pathfinding Visualizer — candidate distribution

Requires **JDK 21+**. Unzip the package, open a terminal in its directory, and run:

```sh
java -jar maze-visualizer.jar
```

The desktop application needs a graphical display. The current GUI provides a
single weighted editor, four algorithms and a preset batch table. Synchronized
dual-panel playback and desktop save/load/history controls are still pending E3.
This is a candidate package, not the final course submission.

## Headless checks and database location

```sh
java -Djava.awt.headless=true -jar maze-visualizer.jar --demo
java -Djava.awt.headless=true -jar maze-visualizer.jar --experiments-demo data/experiments.db
```

On Windows PowerShell, quote `'-Djava.awt.headless=true'`. The experiment demo
creates the specified directory and SQLite schema on first use. Relative paths
are relative to the terminal's current directory. Each invocation adds two
comparison records and keeps earlier history; the 12-row batch is session-only.
The current desktop window does not create a database or save automatically.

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
- `docs/`: proposal, module handoffs, release checklist and contribution evidence.
- `SHA256SUMS`: SHA-256 of each other included file. On macOS run
  `shasum -a 256 -c SHA256SUMS`; on Linux run `sha256sum -c SHA256SUMS`.
  The adjacent `.zip.sha256` verifies the outer download. PowerShell users can
  compare `Get-FileHash PACKAGE.zip -Algorithm SHA256` with that file.

Tested automated environments are recorded per package. CI uses Linux with
Java 21 and 25. Windows commands are supplied but Windows execution and desktop
interaction require a member's verification. See `docs/release-checklist.md`
for the remaining acceptance steps and `docs/contributions.md` for ownership.

Dependencies and references are documented in the source README and `pom.xml`;
the source Maven Wrapper and bundled SQLite driver retain their license files.
