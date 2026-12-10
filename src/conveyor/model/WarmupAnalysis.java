package conveyor.model;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.Arrays;
import java.util.Locale;

public final class WarmupAnalysis {
    static final double OBSERVATION = 100_000;
    static final int DEVICES = 5;
    static final String[] METRICS = {"throughput", "mean_residence", "mean_busy", "U1", "U2", "U3", "U4", "U5"};
    static final double[] EPSILON = {0.02, 0.5, 0.1, 0.02, 0.02, 0.02, 0.02, 0.02};
    private static final int RUNS = 10;
    private static final double[] WARMUPS = {0, 2_000, 10_000};

    public static void main(String[] args) throws IOException {
        try (PrintWriter out = new PrintWriter("warmup.csv")) {
            out.println("Q,warmup,observation,run," + String.join(",", METRICS));
            for (int q : new int[]{0, 1}) {
                for (double warmup : WARMUPS) {
                    for (int run = 1; run <= RUNS; run++) {
                        writeRow(out, q, warmup, run, simulate(q, warmup));
                        System.out.printf("Q=%d warmup=%.0f run=%d/%d%n", q, warmup, run, RUNS);
                    }
                }
            }
        }
    }

    static double[] simulate(int q, double warmup) {
        int[] capacities = new int[DEVICES];
        Arrays.fill(capacities, q);
        ConveyorModel model = new ConveyorModel(capacities, OBSERVATION + warmup, warmup);
        model.run();
        SimulationStatistics s = model.getStatistics();
        double[] values = new double[METRICS.length];
        values[0] = s.getThroughput();
        values[1] = s.getMeanResidenceTime();
        values[2] = s.getMeanBusyDevices();
        System.arraycopy(s.getDeviceUtilizations(), 0, values, 3, DEVICES);
        for (double value : values) if (!Double.isFinite(value)) throw new IllegalStateException("Non-finite response");
        return values;
    }

    static void writeRow(PrintWriter out, int q, double warmup, int run, double[] values) throws IOException {
        out.printf(Locale.ROOT, "%d,%.0f,%.0f,%d", q, warmup, OBSERVATION, run);
        for (double value : values) out.printf(Locale.ROOT, ",%.9f", value);
        out.println();
        if (out.checkError()) throw new IOException("CSV write failed");
    }
}
