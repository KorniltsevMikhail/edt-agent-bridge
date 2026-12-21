// SPDX-License-Identifier: AGPL-3.0-only
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

/**
 * Self-contained Java 17 builder and p2 update-site packager for EDT 2025.1.
 * Usage:
 *   java tools/BuildBridge2025.java [--edt-home PATH] [--java-home PATH] [--qualifier TAG]
 */
public class BuildBridge2025 {
    private static final String DEFAULT_EDT = "C:\\Program Files\\1C\\1CE\\components\\1c-edt-2025.1.5+34-x86_64";
    private static final String DEFAULT_JAVA = "C:\\Program Files\\1C\\1CE\\components\\axiom-jdk-full-17.0.16+12-x86_64";

    public static void main(String[] args) throws Exception {
        String edtArg = DEFAULT_EDT;
        String javaArg = DEFAULT_JAVA;
        String qualifier = "20261221edt2025";
        for (int i = 0; i < args.length; i++) {
            if ("--edt-home".equals(args[i]) && i + 1 < args.length) edtArg = args[++i];
            else if ("--java-home".equals(args[i]) && i + 1 < args.length) javaArg = args[++i];
            else if ("--qualifier".equals(args[i]) && i + 1 < args.length) qualifier = args[++i];
        }
        if (!qualifier.matches("[A-Za-z0-9_-]+")) {
            throw new IllegalArgumentException("Invalid OSGi qualifier: " + qualifier);
        }

        Path root = Path.of("").toAbsolutePath().normalize();
        if (!Files.isRegularFile(root.resolve("agent-bridge/source-includes.txt"))) {
            throw new IllegalStateException("Run BuildBridge2025 from the edt-agent-bridge repository root.");
        }
        Path edt = Path.of(edtArg).toAbsolutePath().normalize();
        Path javaHome = Path.of(javaArg).toAbsolutePath().normalize();
        Path javacExe = javaHome.resolve("bin/javac.exe");
        Path javaExe = javaHome.resolve("bin/java.exe");
        if (!Files.isRegularFile(javacExe)) throw new IllegalStateException("javac.exe not found: " + javacExe);
        if (!Files.isRegularFile(edt.resolve("configuration/org.eclipse.equinox.simpleconfigurator/bundles.info"))) {
            throw new IllegalStateException("EDT bundles.info not found under: " + edt);
        }

        String version = "1.4.0." + qualifier;
        Path dist = root.resolve("dist");
        Path work = dist.resolve("build-" + qualifier);
        if (Files.exists(work)) deleteRecursive(work);
        Path classesDir = work.resolve("classes");
        Files.createDirectories(classesDir);

        // 1. Parse bundles.info
        List<String> classpath = new ArrayList<>();
        Map<String, Path> bundleMap = new LinkedHashMap<>();
        List<String> publisherBundles = new ArrayList<>();
        List<String> bundleLines = Files.readAllLines(
                edt.resolve("configuration/org.eclipse.equinox.simpleconfigurator/bundles.info"),
                StandardCharsets.UTF_8);
        for (String rawLine : bundleLines) {
            String line = rawLine.replace("\uFEFF", "").trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] parts = line.split(",");
            if (parts.length < 3) continue;
            String bsn = parts[0];
            if (bsn.startsWith("com.codepilot1c.")) continue;
            String loc = parts[2];
            Path resolved = loc.startsWith("file:")
                    ? Path.of(URI.create(loc))
                    : edt.resolve(loc);
            resolved = resolved.toAbsolutePath().normalize();
            if (!Files.exists(resolved)) continue;
            classpath.add(resolved.toString());
            bundleMap.put(bsn, resolved);
            if (!bsn.startsWith("com._1c.") && !bsn.startsWith("com.e1c.")
                    && !bsn.startsWith("tormozit.") && !bsn.startsWith("com.company1c.")) {
                if (resolved.startsWith(edt)) {
                    parts[2] = edt.relativize(resolved).toString().replace("\\", "/");
                } else {
                    parts[2] = resolved.toUri().toString();
                }
                publisherBundles.add(String.join(",", parts));
            }
        }
        if (classpath.isEmpty()) throw new IllegalStateException("No EDT bundles found in bundles.info");

        // 2. Collect sources from source-includes.txt
        List<Path> sources = new ArrayList<>();
        for (String line : Files.readAllLines(root.resolve("agent-bridge/source-includes.txt"), StandardCharsets.UTF_8)) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
            Path p = root.resolve(trimmed).toAbsolutePath().normalize();
            if (!Files.isRegularFile(p)) throw new IllegalStateException("Missing source file: " + trimmed);
            sources.add(p);
        }
        System.out.println("Compiling " + sources.size() + " sources against " + classpath.size() + " EDT bundles...");

        // 3. Compile with javac
        List<String> argLines = new ArrayList<>();
        argLines.add("--release");
        argLines.add("17");
        argLines.add("-encoding");
        argLines.add("UTF-8");
        argLines.add("-Xmaxerrs");
        argLines.add("100");
        argLines.add("-classpath");
        argLines.add("\"" + String.join(";", classpath).replace("\\", "/") + "\"");
        argLines.add("-d");
        argLines.add("\"" + classesDir.toString().replace("\\", "/") + "\"");
        for (Path s : sources) {
            argLines.add("\"" + s.toString().replace("\\", "/") + "\"");
        }
        Path argFile = work.resolve("javac.args");
        Files.write(argFile, argLines, StandardCharsets.UTF_8);

        Path compileLog = work.resolve("compile.log");
        ProcessBuilder pb = new ProcessBuilder(
                javacExe.toString(),
                "-J-Djdk.jar.maxSignatureFileSize=32000000",
                "@" + argFile.toString());
        pb.redirectErrorStream(true);
        pb.redirectOutput(compileLog.toFile());
        Process proc = pb.start();
        int rc = proc.waitFor();
        if (rc != 0) {
            String log = Files.readString(compileLog, StandardCharsets.UTF_8);
            System.err.println(log.length() > 12000 ? log.substring(log.length() - 12000) : log);
            throw new IllegalStateException("javac failed with exit code " + rc);
        }
        System.out.println("Compilation succeeded.");

        // 4. Package plugin JARs
        Path p2Source = work.resolve("p2-source");
        Path pluginsOut = p2Source.resolve("plugins");
        Path featuresOut = p2Source.resolve("features");
        Files.createDirectories(pluginsOut);
        Files.createDirectories(featuresOut);

        Pattern pkgPattern = Pattern.compile("^package\\s+([\\w.]+);", Pattern.MULTILINE);
        for (String shortName : List.of("core", "ui")) {
            String bundle = "com.codepilot1c." + shortName;
            Path base = root.resolve("bundles/" + bundle);
            String manifest = Files.readString(base.resolve("META-INF/MANIFEST.MF"), StandardCharsets.UTF_8)
                    .replace("\uFEFF", "")
                    .replace("\r\n", "\n");
            manifest = manifest.replaceAll("(?s)Bundle-ClassPath:.*?(?=\\n\\S|\\z)", "Bundle-ClassPath: .");
            manifest = manifest.replaceAll("(?m)^Bundle-Version:.*$", "Bundle-Version: " + version);
            manifest = manifest.replaceAll("(?m)^Bundle-Name:.*$",
                    "Bundle-Name: EDT Agent Bridge (EDT 2025.1) " + shortName.toUpperCase(Locale.ROOT));
            manifest = manifest.replaceAll("(?m)^Bundle-Vendor:.*$",
                    "Bundle-Vendor: EDT Agent Bridge contributors; original CodePilot authors");

            TreeSet<String> pkgs = new TreeSet<>();
            for (Path s : sources) {
                if (s.startsWith(base)) {
                    String content = Files.readString(s, StandardCharsets.UTF_8);
                    Matcher m = pkgPattern.matcher(content);
                    if (m.find()) pkgs.add(m.group(1));
                }
            }
            manifest = manifest.replaceAll("(?s)Export-Package:.*?(?=\\n\\S|\\z)",
                    "Export-Package: " + String.join(",\n ", pkgs));
            String folded = foldManifest(manifest);

            Path jarPath = pluginsOut.resolve(bundle + "_" + version + ".jar");
            try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(jarPath))) {
                addBytes(zos, "META-INF/MANIFEST.MF", folded.getBytes(StandardCharsets.UTF_8));
                Path classRoot = classesDir.resolve("com/codepilot1c/" + shortName);
                try (var stream = Files.walk(classRoot)) {
                    for (Path f : stream.filter(Files::isRegularFile).toList()) {
                        String rel = classesDir.relativize(f).toString().replace("\\", "/");
                        addFile(zos, rel, f);
                    }
                }
                for (String folder : List.of("OSGI-INF", "schema", "resources")) {
                    Path dir = base.resolve(folder);
                    if (Files.isDirectory(dir)) {
                        try (var stream = Files.walk(dir)) {
                            for (Path f : stream.filter(Files::isRegularFile).toList()) {
                                String rel = base.relativize(f).toString().replace("\\", "/");
                                if (rel.contains("__pycache__") || rel.endsWith(".pyc") || rel.endsWith(".pyo")) continue;
                                addFile(zos, rel, f);
                            }
                        }
                    }
                }
                addFile(zos, "plugin.xml", base.resolve("plugin.xml"));
                Path srcRoot = base.resolve("src");
                try (var stream = Files.walk(srcRoot)) {
                    for (Path f : stream.filter(Files::isRegularFile).toList()) {
                        String rel = srcRoot.relativize(f).toString().replace("\\", "/");
                        if (rel.endsWith(".properties") || rel.endsWith("steps_catalog.json")) {
                            addFile(zos, rel, f);
                        }
                    }
                }
                addFile(zos, "LICENSE", root.resolve("LICENSE"));
                addFile(zos, "THIRD_PARTY_NOTICES.md", root.resolve("THIRD_PARTY_NOTICES.md"));
            }
            System.out.println("Packed " + jarPath.getFileName() + " (" + Files.size(jarPath) + " bytes)");
        }

        // 5. Package feature JAR
        String licenseText = escapeXml(Files.readString(root.resolve("LICENSE"), StandardCharsets.UTF_8));
        String featureXml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<feature id=\"com.codepilot1c.feature\" label=\"EDT Agent Bridge (EDT 2025.1)\" version=\"" + version + "\""
                + " provider-name=\"EDT Agent Bridge contributors; original CodePilot authors\">\n"
                + "  <description>Native EDT MCP tools, BSL analysis, metadata/forms editing and debugging for EDT 2025.1. No embedded chat or LLM accounts.</description>\n"
                + "  <copyright>Original CodePilot1C authors and EDT Agent Bridge contributors. See THIRD_PARTY_NOTICES.md for source attribution.</copyright>\n"
                + "  <license url=\"https://www.gnu.org/licenses/agpl-3.0.html\">" + licenseText + "</license>\n"
                + "  <plugin id=\"com.codepilot1c.core\" version=\"" + version + "\" download-size=\"0\" install-size=\"0\" unpack=\"false\"/>\n"
                + "  <plugin id=\"com.codepilot1c.ui\" version=\"" + version + "\" download-size=\"0\" install-size=\"0\" unpack=\"false\"/>\n"
                + "</feature>\n";
        Path featureJar = featuresOut.resolve("com.codepilot1c.feature_" + version + ".jar");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(featureJar))) {
            addBytes(zos, "feature.xml", featureXml.getBytes(StandardCharsets.UTF_8));
            addFile(zos, "LICENSE", root.resolve("LICENSE"));
            addFile(zos, "THIRD_PARTY_NOTICES.md", root.resolve("THIRD_PARTY_NOTICES.md"));
        }

        // 6. Run Eclipse p2 FeaturesAndBundlesPublisher and CategoryPublisher
        Path siteDir = work.resolve("update-site");
        Path pubConfig = work.resolve("publisher-configuration");
        Path pubWorkspace = work.resolve("publisher-workspace");
        Files.createDirectories(siteDir);
        Files.createDirectories(pubConfig.resolve("org.eclipse.equinox.simpleconfigurator"));
        Files.write(pubConfig.resolve("org.eclipse.equinox.simpleconfigurator/bundles.info"),
                publisherBundles, StandardCharsets.UTF_8);

        Path launcherJar = bundleMap.get("org.eclipse.equinox.launcher");
        Path simpleConfigJar = bundleMap.get("org.eclipse.equinox.simpleconfigurator");
        Path osgiJar = bundleMap.get("org.eclipse.osgi");
        if (launcherJar == null || simpleConfigJar == null || osgiJar == null) {
            throw new IllegalStateException("Required Equinox launcher/p2 bundles missing in EDT.");
        }

        String simpleName = simpleConfigJar.getFileName().toString();
        String osgiRel = edt.relativize(osgiJar).toString().replace("\\", "/");
        String configIni = "org.eclipse.equinox.simpleconfigurator.configUrl=" + escapeProp("file:org.eclipse.equinox.simpleconfigurator/bundles.info") + "\n"
                + "osgi.bundles=" + escapeProp("reference:file:" + simpleName + "@1:start") + "\n"
                + "osgi.framework=" + escapeProp("file:" + osgiRel) + "\n"
                + "osgi.bundles.defaultStartLevel=4\n"
                + "osgi.configuration.cascaded=false\n"
                + "eclipse.application=org.eclipse.equinox.p2.publisher.FeaturesAndBundlesPublisher\n";
        Files.writeString(pubConfig.resolve("config.ini"), configIni, StandardCharsets.UTF_8);

        System.out.println("Running Eclipse p2 FeaturesAndBundlesPublisher...");
        runProcess(List.of(
                javaExe.toString(),
                "-jar", launcherJar.toString(),
                "-install", edt.toString(),
                "-configuration", pubConfig.toString(),
                "-data", pubWorkspace.toString(),
                "-nosplash", "-clean",
                "-application", "org.eclipse.equinox.p2.publisher.FeaturesAndBundlesPublisher",
                "-source", p2Source.toString(),
                "-metadataRepository", siteDir.toUri().toString(),
                "-artifactRepository", siteDir.toUri().toString(),
                "-publishArtifacts", "-compress"
        ), work.resolve("publisher.log"));

        if (!Files.isRegularFile(siteDir.resolve("content.jar"))) {
            throw new IllegalStateException("content.jar not generated by p2 publisher.");
        }

        String categoryXml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<site>\n"
                + "  <feature id=\"com.codepilot1c.feature\" version=\"" + version + "\" url=\"features/com.codepilot1c.feature_" + version + ".jar\">\n"
                + "    <category name=\"edt-agent-bridge\"/>\n"
                + "  </feature>\n"
                + "  <category-def name=\"edt-agent-bridge\" label=\"EDT Agent Bridge (EDT 2025.1)\"/>\n"
                + "</site>\n";
        Path categoryFile = work.resolve("category.xml");
        Files.writeString(categoryFile, categoryXml, StandardCharsets.UTF_8);

        System.out.println("Running Eclipse p2 CategoryPublisher...");
        runProcess(List.of(
                javaExe.toString(),
                "-jar", launcherJar.toString(),
                "-install", edt.toString(),
                "-configuration", pubConfig.toString(),
                "-data", pubWorkspace.toString(),
                "-nosplash", "-clean",
                "-application", "org.eclipse.equinox.p2.publisher.CategoryPublisher",
                "-metadataRepository", siteDir.toUri().toString(),
                "-categoryDefinition", categoryFile.toUri().toString(),
                "-compress"
        ), work.resolve("category-publisher.log"));

        // Clean local path names from content.jar and artifacts.jar
        for (String[] pair : new String[][]{{"content.jar", "content.xml"}, {"artifacts.jar", "artifacts.xml"}}) {
            Path repoJar = siteDir.resolve(pair[0]);
            String xml;
            try (ZipFile zf = new ZipFile(repoJar.toFile())) {
                xml = new String(zf.getInputStream(zf.getEntry(pair[1])).readAllBytes(), StandardCharsets.UTF_8);
            }
            xml = xml.replaceFirst("(<repository\\b[^>]*?\\bname=)([\"']).*?\\2", "$1$2EDT Agent Bridge (EDT 2025.1)$2");
            xml = xml.replaceAll("file:[^\"'<>\\s]*category\\.xml\\.edt-agent-bridge", "category.edt-agent-bridge");
            try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(repoJar))) {
                addBytes(zos, pair[1], xml.getBytes(StandardCharsets.UTF_8));
            }
        }

        // 7. Zip update-site into dist/
        Path outZip = dist.resolve("edt-agent-bridge-" + version + "-update-site.zip");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(outZip));
             var stream = Files.walk(siteDir)) {
            for (Path f : stream.filter(Files::isRegularFile).sorted().toList()) {
                String rel = siteDir.relativize(f).toString().replace("\\", "/");
                addFile(zos, rel, f);
            }
        }
        System.out.println("SUCCESS: " + outZip + " (" + Files.size(outZip) + " bytes)");
    }

    private static void runProcess(List<String> cmd, Path logFile) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        pb.redirectOutput(logFile.toFile());
        Process p = pb.start();
        int rc = p.waitFor();
        if (rc != 0) {
            String log = Files.exists(logFile) ? Files.readString(logFile, StandardCharsets.UTF_8) : "";
            System.err.println(log.length() > 12000 ? log.substring(log.length() - 12000) : log);
            throw new IllegalStateException("Command failed (exit " + rc + "): " + cmd.get(0));
        }
    }

    private static String foldManifest(String manifest) {
        StringBuilder sb = new StringBuilder();
        for (String line : manifest.trim().split("\n")) {
            String rem = line;
            while (rem.getBytes(StandardCharsets.UTF_8).length > 70) {
                int cut = Math.min(70, rem.length());
                while (rem.substring(0, cut).getBytes(StandardCharsets.UTF_8).length > 70) cut--;
                sb.append(rem, 0, cut).append("\r\n");
                rem = " " + rem.substring(cut);
            }
            sb.append(rem).append("\r\n");
        }
        sb.append("\r\n");
        return sb.toString();
    }

    private static String escapeProp(String s) {
        return s.replace("\\", "\\\\").replace(":", "\\:");
    }

    private static String escapeXml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static void addBytes(ZipOutputStream zos, String name, byte[] data) throws IOException {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(data);
        zos.closeEntry();
    }

    private static void addFile(ZipOutputStream zos, String name, Path file) throws IOException {
        zos.putNextEntry(new ZipEntry(name));
        Files.copy(file, zos);
        zos.closeEntry();
    }

    private static void deleteRecursive(Path dir) throws IOException {
        try (var stream = Files.walk(dir)) {
            for (Path p : stream.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }
}
