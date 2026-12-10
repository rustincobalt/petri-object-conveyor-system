package conveyor.model;

import conveyor.trackingpart.PartPlace;
import lib.PetriObj.PetriP;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Influence of device count with no buffers; times are in minutes. */
public final class DeviceCountAnalysis {
    private static final int MIN_DEVICES = 2, MAX_DEVICES = 10, RUNS = 20;
    private static final double WARMUP = 2000, OBSERVATION = 10000;
    private static final double ARRIVAL = .25, SERVICE = 1, MOVEMENT = 1;
    private static final Object CONSTRUCTION_LOCK = new Object();
    private static final String METRICS = "throughput,residence,residence_sd,mean_utilization,mean_busy,busy_variance,unfinished_end,net_backlog_growth_per_min";
    private record Result(int devices, int run, double[] values, double[] utilizations) {}

    public static void main(String[] args) throws Exception {
        int workers = args.length > 0 ? Integer.parseInt(args[0]) : 4;
        boolean smoke = args.length > 1 && args[1].equals("--smoke");
        int runs = smoke ? 2 : RUNS;
        double warmup = smoke ? 20 : WARMUP, observation = smoke ? 100 : OBSERVATION;
        String prefix = smoke ? "smoke-" : "";
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        CompletionService<Result> completion = new ExecutorCompletionService<>(pool);
        Map<Integer, List<Result>> groups = new TreeMap<>();
        long start = System.nanoTime();
        try (PrintWriter raw = new PrintWriter(prefix + "device-count-runs.csv")) {
            raw.println("devices,Q,arrival,service,movement,return_delay,warmup,observation,run," + METRICS + ",device_utilizations");
            for (int n = MIN_DEVICES; n <= MAX_DEVICES; n++) {
                groups.put(n, new ArrayList<>());
                for (int i = 1; i <= runs; i++) {
                    int devices = n, run = i;
                    completion.submit(() -> simulate(devices, run, warmup, observation));
                }
            }
            int total = groups.size() * runs;
            for (int i = 1; i <= total; i++) {
                Result r = completion.take().get();
                List<Result> group = groups.get(r.devices());
                group.add(r);
                raw.print(settings(r.devices(), warmup, observation) + "," + r.run());
                writeValues(raw, r.values());
                raw.println(",\"" + Arrays.toString(r.utilizations()) + "\"");
                raw.flush();
                if (raw.checkError()) throw new IOException("Cannot write run results");
                if (group.size() == runs || i % 10 == 0)
                    System.out.printf(Locale.ROOT, "%d/%d runs; N=%d (%d/%d); %.1f s%n",
                            i,total,r.devices(),group.size(),runs,(System.nanoTime()-start)/1e9);
            }
            writeSummary(prefix + "device-count-summary.csv", groups, warmup, observation, runs);
        } finally { pool.shutdownNow(); }
    }

    private static Result simulate(int n, int run, double warmup, double observation) {
        double duration = warmup + observation;
        ConveyorModel model;
        synchronized (CONSTRUCTION_LOCK) {
            model = new ConveyorModel(new int[n], duration, ARRIVAL, SERVICE, MOVEMENT, n*MOVEMENT, warmup);
        }
        int[] totalCompleted = model.run();
        SimulationStatistics s = model.getStatistics();
        double[] u = s.getDeviceUtilizations();
        // Count actual unfinished parts, including those moving on the conveyor.
        // A shared place is counted once; the generator's scheduled arrival is not a part yet.
        Set<PetriP> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        long unfinished = 0;
        for (var object : model.getModel().getListObj()) {
            for (var place : object.getNet().getListP()) {
                if (place instanceof PartPlace part && seen.add(place) && !part.isPartStorage())
                    unfinished += place.getMark();
            }
            if (!object.getNet().getName().equals("Generator"))
                for (var transition : object.getNet().getListT()) unfinished += transition.getBuffer();
        }
        long accounted = unfinished + Arrays.stream(totalCompleted).asLongStream().sum();
        if (Math.abs(accounted - Math.round(duration / ARRIVAL)) > 1)
            throw new IllegalStateException("Part conservation mismatch");
        double[] values = {s.getThroughput(), s.getMeanResidenceTime(), s.getResidenceTimeStdDev(),
                Arrays.stream(u).average().orElseThrow(), s.getMeanBusyDevices(), s.getBusyDeviceVariance(),
                unfinished, 1/ARRIVAL - s.getThroughput()};
        for (double v : values) if (!Double.isFinite(v)) throw new IllegalStateException("Nonfinite statistic");
        if (unfinished < 0 || Math.abs(Arrays.stream(u).sum()-s.getMeanBusyDevices()) > 1e-8)
            throw new IllegalStateException("Inconsistent statistics");
        return new Result(n, run, values, u);
    }

    private static void writeSummary(String file, Map<Integer,List<Result>> groups,
                                     double warmup, double observation, int runs) throws IOException {
        try (PrintWriter out = new PrintWriter(file)) {
            out.print("devices,Q,arrival,service,movement,return_delay,warmup,observation,runs," + METRICS);
            for (String m : METRICS.split(",")) out.print("," + m + "_between_run_sd");
            for (String m : METRICS.split(",")) out.print("," + m + "_estimated_half_width95");
            out.println(",mean_device_utilizations");
            for (var entry : groups.entrySet()) {
                int n = entry.getKey();
                List<Result> group = entry.getValue();
                double[] mean = new double[METRICS.split(",").length], sd = new double[mean.length], u = new double[n];
                for (Result r : group) {
                    for (int j = 0; j < mean.length; j++) mean[j] += r.values()[j]/runs;
                    for (int j = 0; j < n; j++) u[j] += r.utilizations()[j]/runs;
                }
                for (Result r : group) for (int j = 0; j < mean.length; j++) sd[j] += Math.pow(r.values()[j]-mean[j],2);
                for (int j = 0; j < mean.length; j++) sd[j] = Math.sqrt(sd[j]/(runs-1));
                out.print(settings(n,warmup,observation) + "," + runs);
                writeValues(out,mean); writeValues(out,sd);
                writeValues(out,Arrays.stream(sd).map(x -> x*Math.sqrt(20.0/runs)).toArray());
                out.println(",\"" + Arrays.toString(u) + "\"");
            }
            if (out.checkError()) throw new IOException("Cannot write summary");
        }
    }
    private static String settings(int n, double warmup, double observation) {
        return n + ",0," + ARRIVAL + "," + SERVICE + "," + MOVEMENT + "," + n*MOVEMENT + "," + warmup + "," + observation;
    }
    private static void writeValues(PrintWriter out, double[] values) {
        for (double v : values) out.printf(Locale.ROOT, ",%.9f", v);
    }
}
