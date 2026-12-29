import java.io.File;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LoggerContext;

public class Repro {
    public static void main(String[] args) {
        File logs = new File(System.getProperty("outdir"), "logs");
        File onDemandDir = new File(logs, "ondemand");
        File onDemandFile = new File(onDemandDir, "app.log");
        File directDir = new File(logs, "direct");
        File eagerFile = new File(logs, "eager/app.log");
        File notWritable = new File(logs, "notwritable");
        notWritable.mkdirs();
        notWritable.setWritable(false);
        File precreated = new File(logs, "precreated");
        new File(precreated, "sub").mkdirs();
        precreated.setWritable(false);
        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        String[] others = {"file", "rollingraf", "raf", "mmap"};
        boolean[] otherDirAtStart = new boolean[others.length];
        boolean[] otherFileAtStart = new boolean[others.length];
        for (int i = 0; i < others.length; i++) {
            File dir = new File(logs, others[i]);
            String[] names = dir.list();
            otherDirAtStart[i] = dir.exists();
            otherFileAtStart[i] = names != null && names.length > 0;
        }
        boolean notWritableAppender = context.getConfiguration().getAppender("NOT_WRITABLE") != null;
        boolean precreatedAppender = context.getConfiguration().getAppender("PRECREATED") != null;
        LogManager.getLogger("precreated").info("event into the directory created before startup");
        File precreatedFile = new File(precreated, "sub/app.log");
        boolean precreatedWritten = precreatedFile.isFile() && precreatedFile.length() > 0;
        precreated.setWritable(true);
        notWritable.setWritable(true);
        LogManager.getLogger("notwritable").info("event after the directory became writable");
        File notWritableFile = new File(notWritable, "sub/app.log");
        boolean notWritableWritten = notWritableFile.isFile() && notWritableFile.length() > 0;
        for (String other : others) {
            LogManager.getLogger(other).info("first event");
        }
        boolean onDemandDirAtStart = onDemandDir.exists();
        boolean onDemandFileAtStart = onDemandFile.exists();
        boolean directDirAtStart = directDir.exists();
        boolean eagerFileAtStart = eagerFile.exists();
        LogManager.getLogger("ondemand").info("first ondemand event");
        LogManager.getLogger("direct").info("first direct event");
        boolean onDemandFileAfterEvent = onDemandFile.isFile() && onDemandFile.length() > 0;
        String[] directFiles = directDir.list();
        boolean directFileAfterEvent = directFiles != null && directFiles.length == 1;
        context.stop();
        System.out.println((onDemandDirAtStart ? "FAIL" : "PASS") + " createOnDemand=true parent dir before first event exists=" + onDemandDirAtStart);
        System.out.println((onDemandFileAtStart ? "FAIL" : "PASS") + " createOnDemand=true file before first event exists=" + onDemandFileAtStart);
        System.out.println((directDirAtStart ? "FAIL" : "PASS") + " createOnDemand=true direct-write parent dir before first event exists=" + directDirAtStart);
        System.out.println((onDemandFileAfterEvent ? "PASS" : "FAIL") + " createOnDemand=true file after first event written=" + onDemandFileAfterEvent + " bytes=" + onDemandFile.length());
        System.out.println((directFileAfterEvent ? "PASS" : "FAIL") + " createOnDemand=true direct-write file after first event written=" + directFileAfterEvent);
        System.out.println((eagerFileAtStart ? "PASS" : "FAIL") + " control createOnDemand=false file at startup exists=" + eagerFileAtStart);
        System.out.println((notWritableAppender ? "PASS" : "FAIL") + " directory not writable at startup: appender created=" + notWritableAppender);
        System.out.println((notWritableWritten ? "PASS" : "FAIL") + " directory not writable at startup: event written after it became writable=" + notWritableWritten);
        System.out.println((precreatedAppender ? "PASS" : "FAIL") + " directory created before startup, parent not writable: appender created=" + precreatedAppender);
        System.out.println((precreatedWritten ? "PASS" : "FAIL") + " directory created before startup, parent not writable: event written=" + precreatedWritten);
        for (int i = 0; i < others.length; i++) {
            File dir = new File(logs, others[i]);
            long bytes = 0;
            String[] names = dir.list();
            if (names != null) {
                for (String name : names) {
                    bytes += new File(dir, name).length();
                }
            }
            System.out.println("INFO " + others[i] + " createOnDemand=true dir at startup=" + otherDirAtStart[i] + " file at startup=" + otherFileAtStart[i] + " bytes after first event=" + bytes);
        }
    }
}
