package qz.ui;

import qz.App;
import qz.printer.PrintOutput;

import java.awt.GraphicsEnvironment;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import javax.swing.SwingUtilities;

/** Local, best-effort UI telemetry for authorized print requests; never affects print results. */
public final class PrintActivity {
    public static final String PREFERENCE = "dmb.ui.printActivity";
    private static final System.Logger LOG = System.getLogger(PrintActivity.class.getName());
    private static final AtomicLong IDS = new AtomicLong();
    private static final ThreadLocal<Job> CURRENT = new ThreadLocal<>();
    private static final ConcurrentHashMap<Long,Job> JOBS = new ConcurrentHashMap<>();

    public enum Stage {
        RECEIVING("Receiving print data"),
        QUEUED("Waiting for print processor"),
        LOADING("Processing documents"),
        PREPARING("Preparing print job"),
        SCALING("Applying scaling options"),
        DRIVER_DIALOG("Awaiting print dialog"),
        PREVIEW_QUEUED("Waiting to open print preview"),
        PREVIEW_OPENING("Opening print preview"),
        PREVIEW_WAITING("Awaiting confirmation"),
        PREVIEW_FINISHING("Preparing to print"),
        SUBMITTING("Sending to printer"),
        WRITING("Writing print output"),
        SUBMITTED("Job submitted"),
        COMPLETED("Processing complete"),
        CANCELLED("Print cancelled"),
        FAILED("Print failed");

        final String title;
        Stage(String title) { this.title=title; }
        boolean terminal() { return this == SUBMITTED || this == COMPLETED || this == CANCELLED || this == FAILED; }
    }

    record State(Stage stage, String detail, String target, int done, int total,
                 int pages, long changedAt) {}

    private PrintActivity() {}

    public static boolean enabled(Properties prefs) {
        return prefs == null || Boolean.parseBoolean(prefs.getProperty(PREFERENCE, "true"));
    }

    static boolean available() {
        return !GraphicsEnvironment.isHeadless() && !App.isHeadless() && enabled(App.getUserPrefs());
    }

    public static Job begin() {
        Job job = new Job(IDS.incrementAndGet(), CURRENT.get());
        CURRENT.set(job);
        try {
            if (available()) {
                JOBS.put(job.id, job);
                SwingUtilities.invokeLater(PrintActivityPanel::wake);
            }
        } catch (RuntimeException ex) {
            JOBS.remove(job.id);
            LOG.log(System.Logger.Level.DEBUG, "Print activity unavailable", ex);
        }
        return job;
    }

    public static Job current() { return CURRENT.get(); }

    public static void update(Stage stage, String detail) {
        Job job = current();
        if (job != null) job.update(stage, detail, 0, 0);
    }

    public static void progress(Stage stage, String detail, int done, int total) {
        Job job = current();
        if (job != null) job.update(stage,detail,done,total);
    }

    public static void submitting() {
        Job job = current();
        if (job != null) job.submitting();
    }

    static java.util.Collection<Job> jobs() { return JOBS.values(); }

    static void expire(Job job) { JOBS.remove(job.id,job); }

    /** One instance per WebSocket print call, not per printer or pooled processor. */
    public static final class Job implements AutoCloseable {
        final long id;
        private final Job previous;
        private volatile State state = new State(Stage.RECEIVING,"Preparing received data","",0,0,0,System.nanoTime());
        private boolean submitted, fileOutput;
        volatile boolean dismissed;

        Job(long id, Job previous) { this.id=id; this.previous=previous; }
        State state() { return state; }

        public synchronized void target(PrintOutput output) {
            State s=state;
            // Only show the local printer name; never display file paths, URLs or document contents.
            try {
                fileOutput=output.isSetFile() && !output.isSetHost();
                String target=output.isSetHost()?"Network printer":fileOutput?"File output":
                        output.isSetService()?output.getPrintService().getName():"Print job";
                state=new State(s.stage,s.detail,target,s.done,s.total,s.pages,System.nanoTime());
            } catch (RuntimeException ex) {
                LOG.log(System.Logger.Level.DEBUG,"Unable to read print destination for activity panel",ex);
            }
        }

        public synchronized void pages(int count) {
            State s=state;
            state=new State(s.stage,s.detail,s.target,s.done,s.total,Math.max(0,count),System.nanoTime());
        }

        public synchronized void update(Stage stage, String detail, int done, int total) {
            State s=state;
            if (s.stage.terminal()) return;
            int max=Math.max(0,total);
            state=new State(stage,detail,s.target,Math.max(0,Math.min(done,max)),max,s.pages,System.nanoTime());
        }

        synchronized void submitting() {
            submitted=true;
            update(fileOutput?Stage.WRITING:Stage.SUBMITTING,
                    fileOutput?"Writing requested file":"Submitting print job",0,0);
        }

        public synchronized void complete() {
            if (submitted && !fileOutput) update(Stage.SUBMITTED,"Sent to print destination",0,0);
            else update(Stage.COMPLETED,submitted?"File output written":"No pages submitted",0,0);
        }

        public void cancel() { update(Stage.CANCELLED,"Print job cancelled",0,0); }
        public void fail() { update(Stage.FAILED,"See QZ Tray logs for details",0,0); }

        @Override public void close() {
            if (!state.stage.terminal()) fail();
            if (CURRENT.get()==this) {
                if (previous==null) CURRENT.remove();
                else CURRENT.set(previous);
            }
        }
    }
}
