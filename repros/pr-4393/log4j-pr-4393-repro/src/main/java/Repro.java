import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.lookup.StrSubstitutor;

public final class Repro {

    public static void main(final String[] args) throws Exception {
        System.setProperty("x", "set");
        System.setProperty("p", "a$$b");
        System.setProperty("q", "a$}b");
        final LoggerContext context = (LoggerContext) LogManager.getContext(false);
        final StrSubstitutor substitutor = context.getConfiguration().getStrSubstitutor();
        LogManager.getLogger(Repro.class).info("msg");

        check(substitutor, "escaped-delimiter", "${sys:undefined:-a$:-b}", "a:-b");
        check(substitutor, "escaped-escape", "${sys:undefined:-a$$b}", "a$b");
        check(substitutor, "deferred-lookup-default-var-set", "${sys:x:-$${ctx:k}}", "set");
        check(substitutor, "deferred-lookup-default-var-unset", "${sys:undefined:-$${ctx:k}}", "${ctx:k}");
        check(substitutor, "nested-value-dollar-dollar", "${sys:undefined:-${sys:p}}", "a$$b");
        check(substitutor, "nested-value-dollar-brace", "${sys:undefined:-${sys:q}}", "a$}b");
        check(substitutor, "plain-default-control", "${sys:undefined:-plain}", "plain");
        System.setProperty("LOG_FILE", "myapp.log");
        check(
                substitutor,
                "issue-4001-file-pattern",
                "${sys:undefined:-${sys:LOG_FILE}.%d{yyyy-MM-dd$}.%i.gz}",
                "myapp.log.%d{yyyy-MM-dd}.%i.gz");
        check(substitutor, "unclosed-variable-after-variable", "${sys:x} ${abc", "set ${abc");
        check(substitutor, "escaped-delimiter-in-name", "${sys$:-foo:-d}", "d");
        System.out.println("INFO regex-default-ending-in-escape input=${sys:undefined:-^foo$} observed="
                + substitutor.replace("${sys:undefined:-^foo$}"));
        check(
                substitutor,
                "alternative-property-workaround",
                "${sys:undefined:-${tzPattern}}",
                "%d{HH:mm:ss}{GMT+00}");
        check(
                substitutor,
                "alternative-cbrace-property",
                "${sys:undefined:-%d{HH:mm:ss${CBRACE}{GMT+00${CBRACE}}",
                "%d{HH:mm:ss}{GMT+00}");
        allocation(substitutor, "${sys:x}");
        allocation(substitutor, "${sys:undefined:-plain}");
        allocation(substitutor, "no variables in this text at all");
        for (final String value : new String[] {
            "${sys:java.vendor}", "${ctx:c}", "x$", "$}", "$", "$${sys:java.vendor}", "a$:-b", "${sys:undefined:-x$}y}"
        }) {
            org.apache.logging.log4j.ThreadContext.put("c", value);
            LogManager.getLogger("sec").info("message ${sys:java.vendor} $} {}", value);
        }
        org.apache.logging.log4j.ThreadContext.clearMap();
        for (int i = 0; i < 40; i++) {
            LogManager.getLogger("roll").info("rolling line number {}", i);
        }
        System.out.println(
                "INFO trailing-escape input=${sys:undefined:-a$} observed=" + substitutor.replace("${sys:undefined:-a$}"));
        LogManager.shutdown();

        final String line = new String(
                        Files.readAllBytes(Paths.get(System.getProperty("outdir"), "app.log")), StandardCharsets.UTF_8)
                .trim();
        final long rolled;
        try (java.util.stream.Stream<java.nio.file.Path> files = Files.list(Paths.get(System.getProperty("outdir")))) {
            rolled = files.filter(f -> f.getFileName().toString().matches("roll\\.\\d{4}-\\d\\d-\\d\\d\\.\\d+\\.log\\.gz"))
                    .count();
        }
        System.out.println((rolled > 0 ? "PASS " : "FAIL ")
                + "rolling-file-pattern-escaped-brace expected=roll.<date>.<i>.log.gz files observed=" + rolled);
        final boolean layoutOk = line.matches("\\d\\d:\\d\\d:\\d\\d msg");
        System.out.println((layoutOk ? "PASS " : "FAIL ")
                + "layout-escaped-braces pattern=${sys:undefined.tz:-%d{HH:mm:ss$}{GMT+00$}} expected=<HH:mm:ss> msg observed="
                + line);
    }

    private static void allocation(final StrSubstitutor substitutor, final String input) {
        final com.sun.management.ThreadMXBean bean =
                (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        final long id = Thread.currentThread().getId();
        final int n = 200_000;
        int sink = 0;
        for (int i = 0; i < n; i++) {
            sink += substitutor.replace(input).length();
        }
        final long before = bean.getThreadAllocatedBytes(id);
        for (int i = 0; i < n; i++) {
            sink += substitutor.replace(input).length();
        }
        final long after = bean.getThreadAllocatedBytes(id);
        System.out.println("INFO allocation input=" + input + " bytes-per-replace=" + (after - before) / n + " sink=" + (sink > 0));
    }

    private static void check(
            final StrSubstitutor substitutor, final String name, final String input, final String expected) {
        final String observed = substitutor.replace(input);
        System.out.println((expected.equals(observed) ? "PASS " : "FAIL ") + name + " input=" + input + " expected="
                + expected + " observed=" + observed);
    }
}
