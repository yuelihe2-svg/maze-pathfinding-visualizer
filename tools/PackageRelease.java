import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import javax.xml.parsers.DocumentBuilderFactory;

/** Run from a clean repository root with JDK 21+: java tools/PackageRelease.java */
public class PackageRelease {
    private static final Path ROOT = Path.of("").toAbsolutePath();
    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();

    public static void main(String[] args) throws Exception {
        if (args.length != 0 || !Files.isRegularFile(ROOT.resolve("pom.xml"))) {
            throw new IllegalArgumentException("Run java tools/PackageRelease.java from the repository root");
        }
        String revision = git("rev-parse", "HEAD");
        requireClean(revision);
        Path scratch = Files.createTempDirectory("maze-package-");
        System.out.println("Packaging revision " + revision + "; logs: " + scratch);
        String name = "maze-visualizer-" + revision.substring(0, 12);
        Path bundle = Files.createDirectory(scratch.resolve(name));
        Path evidence = Files.createDirectory(bundle.resolve("validation"));
        var build = new ArrayList<String>(System.getProperty("os.name").startsWith("Windows")
                ? List.of("cmd.exe", "/d", "/c", "mvnw.cmd") : List.of("sh", "./mvnw"));
        build.addAll(List.of("-B", "-ntp", "clean", "verify", "-Dbuild.revision=" + revision));
        run("Build and tests", build, ROOT, evidence.resolve("build.log"));
        Path jar = ROOT.resolve("target/maze-visualizer.jar");
        try (var archive = new JarFile(jar.toFile())) {
            require(revision.equals(archive.getManifest().getMainAttributes().getValue("Build-Revision")),
                    "JAR revision does not match the source revision");
        }
        int tests = collectTestReports(ROOT.resolve("target/surefire-reports"), evidence.resolve("surefire"));
        Path previews = ROOT.resolve("target/test-artifacts");
        for (String preview : List.of("comparison.png", "history.png", "batch.png", "maximum-grid.png", "configured-batch.png", "batch-summary.png",
                "ordered-route.png", "ordered-route-unreachable.png", "ordered-route-maximum.png",
                "optimized-route.png", "optimized-route-minimum.png", "route-search-replay.png", "route-search-replay-minimum.png",
                "route-all-costs.png", "route-all-costs-minimum.png")) {
            require(Files.isRegularFile(previews.resolve(preview)), "Missing rendered UI evidence: " + preview);
        }
        copyTree(previews, evidence.resolve("ui-rendered"));
        run("Packaged algorithm demo", List.of(JAVA, "-Djava.awt.headless=true", "-jar", jar.toString(), "--demo"),
                ROOT, evidence.resolve("algorithms.log"));
        run("E1/E2 integration", List.of(JAVA, "-Djava.awt.headless=true", "-cp", jar.toString(), "examples/E1E2Quickstart.java"),
                ROOT, evidence.resolve("e1-e2.log"));
        run("Ordered waypoint planning", List.of(JAVA, "-Djava.awt.headless=true", "-cp", jar.toString(), "examples/OrderedWaypoints.java"),
                ROOT, evidence.resolve("ordered-waypoints.log"));
        run("Optimal waypoint ordering", List.of(JAVA, "-Djava.awt.headless=true", "-cp", jar.toString(), "examples/OptimizedWaypoints.java"),
                ROOT, evidence.resolve("optimized-waypoints.log"));
        run("Persistence across JVM restarts", List.of(JAVA, "-Djava.awt.headless=true", "-cp", jar.toString(),
                "examples/PersistenceRestartCheck.java", jar.toString()), ROOT, evidence.resolve("restart.log"));
        run("Configured batch and CSV export", List.of(JAVA, "-Djava.awt.headless=true", "-cp", jar.toString(),
                "examples/BatchExperiment.java", evidence.resolve("batch").toString()), ROOT, evidence.resolve("batch.log"));
        requireClean(revision);
        Path source = bundle.resolve("source.zip");
        git("archive", "--format=zip", "--output=" + source, revision);
        try (var archive = new ZipFile(source.toFile())) {
            require(revision.equals(archive.getComment()), "Source archive must identify the tested commit");
        }
        Path extracted = Files.createDirectory(scratch.resolve("source-check"));
        extract(source, extracted);
        run("Build from extracted source", build, extracted, evidence.resolve("source-build.log"));
        require(tests == collectTestReports(extracted.resolve("target/surefire-reports"), evidence.resolve("source-surefire")),
                "Extracted source must run the same number of tests");
        run("Launch extracted source build", List.of(JAVA, "-Djava.awt.headless=true", "-jar",
                extracted.resolve("target/maze-visualizer.jar").toString(), "--demo"), extracted, evidence.resolve("source-launch.log"));
        requireClean(revision);
        Files.copy(jar, bundle.resolve("maze-visualizer.jar"));
        Files.copy(ROOT.resolve("docs/distribution-readme.md"), bundle.resolve("README.md"));
        copyTree(ROOT.resolve("docs"), bundle.resolve("docs"));
        Files.writeString(bundle.resolve("release.properties"), "revision=" + revision
                + "\ncreated.utc=" + Instant.now() + "\njava.version=" + System.getProperty("java.version")
                + "\nos=" + System.getProperty("os.name") + "\narch=" + System.getProperty("os.arch")
                + "\nautomated.tests=" + tests + "\nprocess.restart=PASS\nsource.build=PASS\nconfigured.batch=PASS\nui.component=PASS\nui.rendered=PASS\nmanual.gui=PENDING\nteam.signoff=PENDING\n");
        StringBuilder checksums = new StringBuilder();
        for (Path file : files(bundle)) {
            checksums.append(sha256(file)).append("  ").append(relative(bundle, file)).append('\n');
        }
        Files.writeString(bundle.resolve("SHA256SUMS"), checksums);
        Path output = Files.createDirectories(ROOT.resolve("target/release")).resolve(name + ".zip");
        try (var zip = new ZipOutputStream(Files.newOutputStream(output))) {
            for (Path file : files(bundle)) {
                zip.putNextEntry(new ZipEntry(name + "/" + relative(bundle, file)));
                Files.copy(file, zip); zip.closeEntry();
            }
        }
        Files.writeString(output.resolveSibling(output.getFileName() + ".sha256"),
                sha256(output) + "  " + output.getFileName() + "\n");
        System.out.println("Candidate package: " + output);
        System.out.println(tests + " tests and process restart checks passed; GUI and team sign-off remain pending.");
        try (var paths = Files.walk(scratch)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) { Files.delete(path); }
        }
    }

    private static void requireClean(String revision) throws Exception {
        require(git("status", "--porcelain", "--untracked-files=normal").isBlank(),
                "Commit or preserve local changes before packaging; source and evidence must identify one revision");
        require(revision.equals(git("rev-parse", "HEAD")), "HEAD changed during packaging");
    }

    private static String git(String... arguments) throws Exception {
        var command = new ArrayList<String>(); command.add("git"); command.addAll(List.of(arguments));
        Process process = new ProcessBuilder(command).directory(ROOT.toFile()).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        require(process.waitFor() == 0, "Git failed: " + output);
        return output;
    }

    private static void run(String label, List<String> command, Path directory, Path log) throws Exception {
        System.out.println(label + "...");
        var builder = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).redirectOutput(log.toFile());
        builder.environment().put("JAVA_HOME", System.getProperty("java.home"));
        Process process = builder.start();
        if (!process.waitFor(10, TimeUnit.MINUTES)) {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly().waitFor();
            throw new IllegalStateException(label + " timed out; see " + log);
        }
        if (process.exitValue() != 0) {
            List<String> lines = Files.readAllLines(log);
            lines.subList(Math.max(0, lines.size() - 40), lines.size()).forEach(System.err::println);
            throw new IllegalStateException(label + " failed; see " + log);
        }
    }

    private static int collectTestReports(Path reports, Path destination) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        int tests = 0;
        for (Path file : files(reports)) {
            if (!file.getFileName().toString().startsWith("TEST-") || !file.toString().endsWith(".xml")) { continue; }
            var suite = factory.newDocumentBuilder().parse(file.toFile()).getDocumentElement();
            tests += Integer.parseInt(suite.getAttribute("tests"));
            for (String field : List.of("failures", "errors", "skipped")) {
                require("0".equals(suite.getAttribute(field)), "Release checks require no " + field + ": " + file);
            }
        }
        require(tests > 0, "No test results found; packaging cannot skip tests");
        copyTree(reports, destination);
        return tests;
    }

    private static List<Path> files(Path root) throws Exception {
        try (var paths = Files.walk(root)) { return paths.filter(Files::isRegularFile).sorted().toList(); }
    }

    private static void copyTree(Path source, Path destination) throws Exception {
        for (Path file : files(source)) {
            Path target = destination.resolve(source.relativize(file));
            Files.createDirectories(target.getParent());
            Files.copy(file, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void extract(Path archive, Path destination) throws Exception {
        try (var zip = new ZipFile(archive.toFile())) {
            for (var entry : zip.stream().toList()) {
                Path target = destination.resolve(entry.getName()).normalize();
                require(target.startsWith(destination), "Archive path escapes extraction directory");
                if (entry.isDirectory()) { Files.createDirectories(target); continue; }
                Files.createDirectories(target.getParent());
                try (var input = zip.getInputStream(entry)) { Files.copy(input, target); }
            }
        }
    }

    private static String relative(Path root, Path file) { return root.relativize(file).toString().replace('\\', '/'); }

    private static String sha256(Path file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (var input = new DigestInputStream(Files.newInputStream(file), digest)) {
            input.transferTo(OutputStream.nullOutputStream());
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static void require(boolean condition, String message) {
        if (!condition) { throw new IllegalStateException(message); }
    }
}
