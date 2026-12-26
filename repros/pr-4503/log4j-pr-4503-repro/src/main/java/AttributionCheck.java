import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class AttributionCheck {

    private static final String RESOLVER = "org/apache/logging/log4j/core/config/plugins/util/ResolverUtil.java";
    private static final String CRON = "org/apache/logging/log4j/core/util/CronExpression.java";
    private static final String PICOCLI = "org/apache/logging/log4j/core/tools/picocli/CommandLine.java";

    public static void main(final String[] args) throws IOException {
        final String label = args[0];
        final Path jar = Paths.get(args[1]);
        final Path sources = Paths.get(args[2]);
        System.out.println("== " + label);
        System.out.println("jar:     " + jar.getFileName());
        System.out.println("sources: " + sources.getFileName());
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            report("jar has CronExpression.class", zip.getEntry("org/apache/logging/log4j/core/util/CronExpression.class") != null);
            report("jar has ResolverUtil.class", zip.getEntry("org/apache/logging/log4j/core/config/plugins/util/ResolverUtil.class") != null);
            report("jar has META-INF/LICENSE", zip.getEntry("META-INF/LICENSE") != null);
            report("jar has META-INF/DEPENDENCIES", zip.getEntry("META-INF/DEPENDENCIES") != null);
            final List<String> notice = lines(zip, "META-INF/NOTICE");
            report("jar has META-INF/NOTICE", !notice.isEmpty());
            report("jar NOTICE names Tim Fennell", contains(notice, "Tim Fennell"));
            report("jar NOTICE names Terracotta", contains(notice, "Terracotta"));
            report("jar NOTICE names CronExpression", contains(notice, "CronExpression"));
            System.out.println("jar NOTICE first copyright line: " + first(notice, "Copyright"));
        }
        final List<String> resolver = source(sources, RESOLVER);
        final List<String> cron = source(sources, CRON);
        final List<String> picocli = source(sources, PICOCLI);
        report("ResolverUtil.java has a Tim Fennell copyright line", contains(resolver, "Tim Fennell"));
        report("ResolverUtil.java names Stripes as its origin", contains(resolver, "Stripes</a>") || contains(resolver, "copied from Stripes"));
        report("ResolverUtil.java says it originated from Log4j 1.x", contains(resolver, "originated from Log4j 1.x"));
        report("ResolverUtil.java opens with the ASF header", contains(resolver.subList(0, Math.min(3, resolver.size())), "Licensed to the Apache Software Foundation"));
        report("CronExpression.java has a Terracotta copyright line", contains(cron, "Copyright Terracotta, Inc."));
        report("CronExpression.java has the original Quartz header line", contains(cron, "All content copyright Terracotta, Inc., unless otherwise indicated"));
        report("CronExpression.java opens with the ASF header", contains(cron.subList(0, Math.min(3, cron.size())), "Licensed to the Apache Software Foundation"));
        report("picocli CommandLine.java has the sample footer copyright", contains(picocli, "footer      = \"Copyright (c) 2017\""));
        System.out.println();
    }

    private static void report(final String what, final boolean present) {
        System.out.printf("%-58s %s%n", what, present ? "present" : "absent");
    }

    private static boolean contains(final List<String> lines, final String text) {
        return lines.stream().anyMatch(line -> line.contains(text));
    }

    private static String first(final List<String> lines, final String text) {
        return lines.stream().filter(line -> line.contains(text)).findFirst().orElse("none");
    }

    private static List<String> source(final Path sources, final String name) throws IOException {
        if (Files.isDirectory(sources)) {
            final Path file = sources.resolve(name);
            return Files.exists(file) ? Files.readAllLines(file, StandardCharsets.UTF_8) : new ArrayList<>();
        }
        try (ZipFile zip = new ZipFile(sources.toFile())) {
            return lines(zip, name);
        }
    }

    private static List<String> lines(final ZipFile zip, final String name) throws IOException {
        final List<String> result = new ArrayList<>();
        final ZipEntry entry = zip.getEntry(name);
        if (entry == null) {
            return result;
        }
        try (InputStream in = zip.getInputStream(entry);
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                result.add(line);
            }
        }
        return result;
    }
}
