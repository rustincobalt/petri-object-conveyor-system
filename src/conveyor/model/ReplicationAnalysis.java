package conveyor.model;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.Locale;

public final class ReplicationAnalysis {
    private static final int PILOT_RUNS = 20;
    private static final double BETA = 0.95;
    private static final double WARMUP = 2_000; // Confirm with WarmupAnalysis first.

    public static void main(String[] args) throws IOException {
        double warmup = args.length == 0 ? WARMUP : Double.parseDouble(args[0]);
        try (PrintWriter raw = new PrintWriter("replications.csv");
             PrintWriter summary = new PrintWriter("replication-summary.csv")) {
            raw.println("Q,warmup,observation,run," + String.join(",", WarmupAnalysis.METRICS));
            summary.println("Q,warmup,observation,metric,mean,sample_sd,epsilon,beta,pilot_runs,estimated_required_runs,estimated_half_width");
            for (int q : new int[]{0, 1}) {
                double[][] values = new double[PILOT_RUNS][];
                for (int i = 0; i < PILOT_RUNS; i++) {
                    values[i] = WarmupAnalysis.simulate(q, warmup);
                    WarmupAnalysis.writeRow(raw, q, warmup, i + 1, values[i]);
                    System.out.printf("Q=%d run=%d/%d%n", q, i + 1, PILOT_RUNS);
                }
                for (int j = 0; j < WarmupAnalysis.METRICS.length; j++) {
                    double mean = 0, sumSquares = 0;
                    for (double[] row : values) mean += row[j] / PILOT_RUNS;
                    for (double[] row : values) sumSquares += Math.pow(row[j] - mean, 2);
                    double variance = sumSquares / (PILOT_RUNS - 1);
                    double epsilon = WarmupAnalysis.EPSILON[j];
                    long required = Math.max(1, (long) Math.ceil(variance / (epsilon * epsilon * (1 - BETA))));
                    double halfWidth = Math.sqrt(variance / (PILOT_RUNS * (1 - BETA)));
                    summary.printf(Locale.ROOT, "%d,%.0f,%.0f,%s,%.9f,%.9f,%.9f,%.2f,%d,%d,%.9f%n",
                            q, warmup, WarmupAnalysis.OBSERVATION, WarmupAnalysis.METRICS[j], mean,
                            Math.sqrt(variance), epsilon, BETA, PILOT_RUNS, required, halfWidth);
                }
                if (summary.checkError()) throw new IOException("CSV write failed");
            }
        }
    }
}
