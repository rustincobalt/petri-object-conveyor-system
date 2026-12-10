
package conveyor.model;

import conveyor.trackingpart.PartPlace;
import lib.PetriObj.PetriP;
import lib.PetriObj.PetriSim;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.*;

public final class VerificationRunner {
    private static final double DURATION = 1000;
    private static final double EPS = 1e-8;

    private record Scenario(
            String name,
            int n,
            int q,
            double arrival,
            double service,
            double movement,
            double returning
    ) {}

    public static void main(String[] args) throws IOException {
        Scenario[] scenarios = {
                new Scenario("Baseline", 5, 0, .25, 1, 1, 5),
                new Scenario("Arrival shorter", 5, 0, .1, 1, 1, 5),
                new Scenario("Arrival longer", 5, 0, 2, 1, 1, 5),
                new Scenario("Service shorter", 5, 0, .25, .05, 1, 5),
                new Scenario("Service longer", 5, 0, .25, 2, 1, 5),
                new Scenario("Movement shorter", 5, 0, .25, 1, .1, .5),
                new Scenario("Movement longer", 5, 0, .25, 1, 5, 25),
                new Scenario("Buffer 1", 5, 1, .25, 1, 1, 5),
                new Scenario("Buffer 10", 5, 10, .25, 1, 1, 5),
                new Scenario("Two devices", 2, 0, .25, 1, 1, 2),
                new Scenario("Ten devices", 10, 0, .25, 1, 1, 10),
                new Scenario("Double devices and service", 10, 0, .25, 2, 1, 10)
        };

        try (PrintWriter writer = new PrintWriter("verification.csv")) {
            writer.println(
                    "scenario,devices,Q,arrival_min,service_mean_min," +
                            "movement_min,return_min,duration_min,accounted_parts," +
                            "completed,unfinished,throughput,mean_residence_min," +
                            "residence_sd_min,residence_min,residence_max," +
                            "mean_utilization,mean_busy,busy_variance," +
                            "expected_busy_from_throughput,nominal_throughput_limit," +
                            "device_utilizations,device_completions," +
                            "mean_queues,busy_probabilities"
            );

            for (Scenario c : scenarios) {
                run(c, writer);
            }

            if (writer.checkError()) {
                throw new IOException("CSV write failed");
            }
        }

        System.out.println("Results saved to verification.csv");
    }

    private static void run(Scenario c, PrintWriter writer) {
        int[] capacities = new int[c.n];
        Arrays.fill(capacities, c.q);

        ConveyorModel model = new ConveyorModel(
                capacities, DURATION,
                c.arrival, c.service,
                c.movement, c.returning
        );

        model.run();

        SimulationStatistics s = model.getStatistics();

        long unfinished = checkMarking(model, c);
        verify(s, c, unfinished);
        writeResults(writer, c, s, unfinished);

        System.out.println(c.name + ": passed");
    }

    // Check the final marking and count unfinished parts.
    private static long checkMarking(
            ConveyorModel model, Scenario c
    ) {
        Set<PetriP> seen =
                Collections.newSetFromMap(new IdentityHashMap<>());

        long unfinished = 0;

        for (PetriSim object : model.getModel().getListObj()) {

            // Count parts located in places.
            for (PetriP place : object.getNet().getListP()) {
                if (place instanceof PartPlace part && seen.add(place)) {
                    require(
                            part.getParts().size() == place.getMark(),
                            "Tracking mismatch", c
                    );

                    if (!part.isPartStorage()) {
                        unfinished += place.getMark();
                    }
                }
            }

            // Generator contains no already generated parts
            // inside its transition.
            if (object.getNet().getName().equals("Generator")) {
                continue;
            }

            // Count parts located inside active transitions.
            for (var transition : object.getNet().getListT()) {
                unfinished += transition.getBuffer();
            }

            checkResources(object, c);
        }

        return unfinished;
    }

    // Check resource conservation for a serving device.
    private static void checkResources(PetriSim device, Scenario c) {
        var places = device.getNet().getListP();
        var transitions = device.getNet().getListT();

        int waiting = places[ServingDevice.P_CAPTURED].getMark();
        int active = transitions[ServingDevice.T_PROCESS].getBuffer();
        int capturing = transitions[0].getBuffer();

        int capacity = places[3].getMark();
        int idle = places[4].getMark();

        require(waiting >= 0 && waiting <= c.q,
                "Queue capacity", c);

        require(active >= 0 && active <= 1,
                "Service capacity", c);

        require(capacity + waiting + active + capturing == c.q + 1,
                "Capture resource", c);

        require(idle + active == 1,
                "Service resource", c);
    }

    // Check consistency of the simulation results.
    private static void verify(
            SimulationStatistics s, Scenario c, long unfinished
    ) {
        long accountedParts = s.getCompletedCount() + unfinished;

        // Allow one part of difference at the simulation boundary.
        require(
                Math.abs(accountedParts - DURATION / c.arrival) <= 1.000001,
                "Part conservation", c
        );

        double[] u = s.getDeviceUtilizations();
        double[] p = s.getBusyDeviceProbabilities();

        for (double value : u) {
            require(value >= 0 && value <= 1 + EPS,
                    "Utilization bounds", c);
        }

        for (double value : p) {
            require(value >= 0 && value <= 1 + EPS,
                    "Probability bounds", c);
        }

        require(Math.abs(Arrays.stream(p).sum() - 1) < EPS,
                "Probability normalization", c);

        require(
                Math.abs(Arrays.stream(u).sum() - s.getMeanBusyDevices()) < EPS,
                "Busy count identity", c
        );

        for (double q : s.getMeanQueueLengths()) {
            require(q >= 0 && q <= c.q + EPS,
                    "Mean queue bounds", c);
        }

        for (var part : s.getCompletedParts()) {
            require(
                    part.getResidenceTime() >= 0 &&
                            part.getExitTime() <= DURATION,
                    "Part timestamps", c
            );
        }
    }

    // Write one CSV row.
    private static void writeResults(
            PrintWriter writer, Scenario c,
            SimulationStatistics s, long unfinished
    ) {
        double[] u = s.getDeviceUtilizations();

        // Input parameters.
        writer.printf(Locale.ROOT,
                "%s,%d,%d,%.4f,%.4f,%.4f,%.4f,%.0f,",
                c.name, c.n, c.q, c.arrival,
                c.service, c.movement, c.returning, DURATION
        );

        // Part counts and throughput.
        writer.printf(Locale.ROOT,
                "%d,%d,%d,%.6f,",
                s.getCompletedCount() + unfinished,
                s.getCompletedCount(),
                unfinished,
                s.getThroughput()
        );

        // Residence time statistics.
        writer.printf(Locale.ROOT,
                "%.6f,%.6f,%.6f,%.6f,",
                s.getMeanResidenceTime(),
                s.getResidenceTimeStdDev(),
                s.getMinResidenceTime(),
                s.getMaxResidenceTime()
        );

        // Device statistics and analytical estimates.
        writer.printf(Locale.ROOT,
                "%.6f,%.6f,%.6f,%.6f,%.6f,",
                Arrays.stream(u).average().orElseThrow(),
                s.getMeanBusyDevices(),
                s.getBusyDeviceVariance(),
                s.getThroughput() * c.service,
                Math.min(1 / c.arrival, c.n / c.service)
        );

        // Individual device statistics.
        writer.printf(
                "\"%s\",\"%s\",\"%s\",\"%s\"%n",
                Arrays.toString(u),
                Arrays.toString(s.getCompletedCounts()),
                Arrays.toString(s.getMeanQueueLengths()),
                Arrays.toString(s.getBusyDeviceProbabilities())
        );
    }

    private static void require(
            boolean condition, String check, Scenario c
    ) {
        if (!condition) {
            throw new IllegalStateException(c.name + ": " + check);
        }
    }
}
