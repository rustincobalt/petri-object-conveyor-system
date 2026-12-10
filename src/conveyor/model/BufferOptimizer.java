package conveyor.model;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Two-stage search over all nonnegative allocations of ten buffer spaces. */
public final class BufferOptimizer {
    private static final int DEVICES = 5, SPACES = 10, FINALISTS = 20;
    private static final double WARMUP = 2000, SCREEN_TIME = 10000, FINAL_TIME = 100000;
    private static final int SCREEN_RUNS = 3, FINAL_RUNS = 20;
    private static final double THROUGHPUT_TOLERANCE = .02;
    private static final Object CONSTRUCTION_LOCK = new Object();
    private static final String METRICS = "throughput,residence,residence_sd,mean_busy,busy_variance,U1,U2,U3,U4,U5,utilization_imbalance";
    private static final String ALLOCATION = "Q1,Q2,Q3,Q4,Q5";
    private record Result(int[] q, double[][] runs, double[] mean, double[] sd) {}

    public static void main(String[] args) throws Exception {
        int workers = args.length == 0 ? 4 : Integer.parseInt(args[0]);
        boolean smoke = args.length > 1 && args[1].equals("--smoke");
        if (workers < 1) throw new IllegalArgumentException("workers must be positive");
        List<int[]> all = new ArrayList<>();
        enumerate(new int[DEVICES], 0, SPACES, all);
        if (all.size() != 1001) throw new IllegalStateException("Incorrect search space");
        List<int[]> hypotheses = List.of(new int[]{2,2,2,2,2}, new int[]{0,1,2,3,4},
                new int[]{0,0,1,3,6}, new int[]{0,0,0,0,10}, new int[]{4,3,2,1,0}, new int[]{10,0,0,0,0});
        if (smoke) all = new ArrayList<>(hypotheses);
        String prefix = smoke ? "smoke-" : "";
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        try {
            List<Result> screen = evaluate(pool, all, smoke ? 2 : SCREEN_RUNS,
                    smoke ? 100 : SCREEN_TIME, smoke ? 20 : WARMUP, prefix + "buffer-screen");
            List<int[]> selected = new ArrayList<>();
            // Reserve places for explicit hypotheses; fill remaining slots by screening rank.
            for (int[] q : hypotheses) addUnique(selected, q);
            addUnique(selected, screen.stream().max(Comparator.comparingDouble(r -> r.mean()[0])).orElseThrow().q());
            addUnique(selected, screen.stream().min(Comparator.comparingDouble(r -> r.mean()[10])).orElseThrow().q());
            for (Result r : rank(screen)) {
                if (selected.size() >= FINALISTS) break;
                addUnique(selected, r.q());
            }
            List<Result> refined = evaluate(pool, selected, smoke ? 2 : FINAL_RUNS,
                    smoke ? 200 : FINAL_TIME, smoke ? 20 : WARMUP, prefix + "buffer-final");
            Result best = rank(refined).getFirst();
            System.out.printf(Locale.ROOT, "Recommended %s: throughput %.6f, residence %.6f, imbalance %.6f%n",
                    Arrays.toString(best.q()), best.mean()[0], best.mean()[1], best.mean()[10]);
        } finally { pool.shutdownNow(); }
    }

    private static void enumerate(int[] q, int i, int remaining, List<int[]> all) {
        if (i == q.length - 1) { q[i] = remaining; all.add(q.clone()); return; }
        for (int n = 0; n <= remaining; n++) { q[i] = n; enumerate(q, i + 1, remaining - n, all); }
    }
    private static void addUnique(List<int[]> list, int[] q) {
        if (list.stream().noneMatch(a -> Arrays.equals(a, q))) list.add(q);
    }

    private static double[] simulate(int[] q, double observation, double warmup) {
        ConveyorModel model;
        // The Petri library assigns object IDs using mutable static counters.
        // Serialize construction, not simulation, to avoid duplicate IDs within a model.
        synchronized (CONSTRUCTION_LOCK) {
            model = new ConveyorModel(q, warmup + observation, warmup);
        }
        model.run();
        SimulationStatistics s = model.getStatistics();
        double[] u = s.getDeviceUtilizations();
        double mean = Arrays.stream(u).average().orElseThrow();
        double imbalance = Math.sqrt(Arrays.stream(u).map(x -> (x-mean)*(x-mean)).average().orElseThrow());
        double[] values = {s.getThroughput(), s.getMeanResidenceTime(), s.getResidenceTimeStdDev(),
                s.getMeanBusyDevices(), s.getBusyDeviceVariance(), u[0],u[1],u[2],u[3],u[4],imbalance};
        for (double x : values) if (!Double.isFinite(x)) throw new IllegalStateException("Nonfinite statistic");
        return values;
    }

    private static Result evaluateOne(int[] q, int runs, double observation, double warmup) {
        double[][] values = new double[runs][];
        for (int i = 0; i < runs; i++) values[i] = simulate(q, observation, warmup);
        double[] mean = new double[values[0].length], sd = new double[mean.length];
        for (double[] row : values) for (int j = 0; j < mean.length; j++) mean[j] += row[j] / runs;
        for (double[] row : values) for (int j = 0; j < mean.length; j++) sd[j] += Math.pow(row[j]-mean[j],2);
        for (int j = 0; j < mean.length; j++) sd[j] = Math.sqrt(sd[j]/(runs-1));
        return new Result(q, values, mean, sd);
    }

    private static List<Result> evaluate(ExecutorService pool, List<int[]> configs, int runs,
                                         double observation, double warmup, String name) throws Exception {
        CompletionService<Result> completion = new ExecutorCompletionService<>(pool);
        for (int[] q : configs) completion.submit(() -> evaluateOne(q, runs, observation, warmup));
        List<Result> results = new ArrayList<>();
        long start = System.nanoTime();
        try (PrintWriter raw = new PrintWriter(name + "-runs.csv")) {
            raw.println(ALLOCATION + ",warmup,observation,run," + METRICS);
            for (int i = 1; i <= configs.size(); i++) {
                Result r = completion.take().get();
                results.add(r);
                for (int k = 0; k < runs; k++) {
                    raw.print(allocation(r.q()) + "," + warmup + "," + observation + "," + (k+1));
                    writeValues(raw, r.runs()[k]); raw.println();
                }
                raw.flush();
                if (raw.checkError()) throw new IOException("CSV write failed");
                if (i % 10 == 0 || i == configs.size())
                    System.out.printf(Locale.ROOT, "%s: %d/%d configurations, %.1f s%n", name,i,configs.size(),(System.nanoTime()-start)/1e9);
            }
        }
        double max = results.stream().mapToDouble(r -> r.mean()[0]).max().orElseThrow();
        try (PrintWriter out = new PrintWriter(name + "-summary.csv")) {
            out.print("rank," + ALLOCATION + ",warmup,observation,runs,throughput_within_tolerance," + METRICS);
            for (String m : METRICS.split(",")) out.print("," + m + "_between_run_sd");
            for (String m : METRICS.split(",")) out.print("," + m + "_estimated_half_width95");
            out.println();
            int rank = 0;
            for (Result r : rank(results)) {
                out.print(++rank + "," + allocation(r.q()) + "," + warmup + "," + observation + "," + runs + "," + (max-r.mean()[0] <= THROUGHPUT_TOLERANCE));
                writeValues(out,r.mean()); writeValues(out,r.sd());
                writeValues(out,Arrays.stream(r.sd()).map(s -> s*Math.sqrt(20.0/runs)).toArray());
                out.println();
            }
            if (out.checkError()) throw new IOException("CSV write failed");
        }
        return results;
    }
    private static List<Result> rank(List<Result> results) {
        double max = results.stream().mapToDouble(r -> r.mean()[0]).max().orElseThrow();
        // Fixed reference avoids a non-transitive pairwise tolerance comparator.
        return results.stream().sorted(Comparator
                .comparingInt((Result r) -> max-r.mean()[0] <= THROUGHPUT_TOLERANCE ? 0 : 1)
                .thenComparingDouble(r -> max-r.mean()[0] <= THROUGHPUT_TOLERANCE ? r.mean()[1] : -r.mean()[0])
                .thenComparingDouble(r -> r.mean()[10])
                .thenComparing(r -> allocation(r.q()))).toList();
    }
    private static String allocation(int[] q) {
        return String.join(",",Arrays.stream(q).mapToObj(Integer::toString).toList());
    }
    private static void writeValues(PrintWriter out, double[] values) {
        for (double x : values) out.printf(Locale.ROOT, ",%.9f",x);
    }
}
