package conveyor.model;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.Arrays;
import java.util.Locale;

public final class TransientAnalysis {
    private static final int DEVICE_COUNT = 5;
    private static final int RUNS = 4;
    private static final double DURATION = 100_000;
    private static final double INTERVAL = 1000;

    public static void main(String[] args) throws IOException {
        try (PrintWriter writer = new PrintWriter("transient.csv")) {
            writer.println("Q,run,time,throughput,mean_residence,mean_busy,U1,U2,U3,U4,U5");
            for (int q : new int[]{0, 1}) {
                int[] capacities = new int[DEVICE_COUNT];
                Arrays.fill(capacities, q);
                for (int run = 1; run <= RUNS; run++) {
                    final int runNumber = run;
                    ConveyorModel model = new ConveyorModel(capacities, DURATION);
                    model.runWithObservations(INTERVAL,
                            o -> writeObservation(writer, q, runNumber, o));
                    System.out.printf("Q=%d, run %d/%d completed%n", q, run, RUNS);
                    writer.flush();
                    if (writer.checkError()) throw new IOException("CSV write failed");
                }
            }
        }
        System.out.println("Results saved to transient.csv");
    }

    private static void writeObservation(PrintWriter writer, int q, int run,
                                         ConveyorModel.Observation o) {
        writer.printf(Locale.ROOT, "%d,%d,%.0f,%.8f,%.8f,%.8f",
                q, run, o.time(), o.throughput(), o.meanResidence(), o.meanBusy());
        for (double u : o.utilizations()) writer.printf(Locale.ROOT, ",%.8f", u);
        writer.println();
    }
}
