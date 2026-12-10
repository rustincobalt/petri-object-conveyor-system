package conveyor.model;

import conveyor.trackingpart.Part;
import conveyor.trackingpart.PartPlace;

import java.util.ArrayList;
import java.util.List;
import java.util.Comparator;
import java.util.function.Consumer;
import lib.PetriObj.PetriObjModel;
import lib.PetriObj.PetriSim;

public final class ConveyorModel {
    private static final double DEFAULT_ADJACENT_DELAY = 1.0;
    private static final double DEFAULT_RETURN_DELAY = 5.0;

    private final PetriObjModel model;
    private final PetriSim[] devices;
    private final double duration;
    private final double warmup;
    private boolean started;
    private boolean finished;
    private final SimulationStatistics statistics;
    private double checkpointInterval;
    private double nextCheckpoint;
    private Consumer<Observation> observer;

    public record Observation(double time, double throughput,
                              double meanResidence, double meanBusy,
                              double[] utilizations) {}

    public ConveyorModel(int[] bufferCapacities, double duration) {
        this(bufferCapacities, duration, Generator.DEFAULT_ARRIVAL_INTERVAL,
                ServingDevice.DEFAULT_MEAN_SERVICE_TIME, DEFAULT_ADJACENT_DELAY, DEFAULT_RETURN_DELAY);
    }

    public ConveyorModel(int[] bufferCapacities, double duration, double warmup) {
        this(bufferCapacities, duration, Generator.DEFAULT_ARRIVAL_INTERVAL,
                ServingDevice.DEFAULT_MEAN_SERVICE_TIME, DEFAULT_ADJACENT_DELAY, DEFAULT_RETURN_DELAY, warmup);
    }

    /** All time parameters are in minutes; the service time is an exponential mean. */
    public ConveyorModel(int[] bufferCapacities, double duration,
                         double arrivalInterval, double meanServiceTime,
                         double adjacentDelay, double returnDelay) {
        this(bufferCapacities, duration, arrivalInterval, meanServiceTime, adjacentDelay, returnDelay, 0);
    }

    public ConveyorModel(int[] bufferCapacities, double duration,
                         double arrivalInterval, double meanServiceTime,
                         double adjacentDelay, double returnDelay, double warmup) {
        if (!Double.isFinite(adjacentDelay) || adjacentDelay <= 0.0
                || !Double.isFinite(returnDelay) || returnDelay <= 0.0) {
            throw new IllegalArgumentException("Movement delays must be finite and positive");
        }
        if (bufferCapacities == null || bufferCapacities.length == 0) {
            throw new IllegalArgumentException("At least one serving device is required");
        }
        if (!Double.isFinite(duration) || duration <= 0.0) {
            throw new IllegalArgumentException("Simulation duration must be finite and positive");
        }
        if (!Double.isFinite(warmup) || warmup < 0 || warmup >= duration)
            throw new IllegalArgumentException("Warmup must be in [0, duration)");
        this.duration = duration;
        this.warmup = warmup;

        PetriSim generator = new PetriSim(new Generator(arrivalInterval).getNet());
        devices = new PetriSim[bufferCapacities.length];
        ArrayList<PetriSim> objects = new ArrayList<>();
        objects.add(generator);
        for (int i = 0; i < devices.length; i++) {
            double travelTime = i == devices.length - 1 ? returnDelay : adjacentDelay;
            devices[i] = new PetriSim(new ServingDevice(bufferCapacities[i], travelTime, meanServiceTime).getNet());
            devices[i].setName("Serving Device " + (i + 1));
            objects.add(devices[i]);
        }
        statistics = new SimulationStatistics(devices.length, duration - warmup);
        model = new PetriObjModel(objects) {
            @Override
            public void setCurrentTime(double time) {
                double from = Math.max(warmup, Math.min(getCurrentTime(), duration));
                double to = Math.min(time, duration);
                // Observe the unchanged state up to each crossed checkpoint.
                while (observer != null && nextCheckpoint <= to) {
                    if (nextCheckpoint > from) {
                        statistics.observe(nextCheckpoint - from, devices);
                        from = nextCheckpoint;
                    }
                    observer.accept(observation(nextCheckpoint));
                    nextCheckpoint += checkpointInterval;
                }
                if (to > from) statistics.observe(to - from, devices);
                super.setCurrentTime(time);
            }
        };
        model.setProtocolPrint(false);
        model.setStatistics(false);

        // Keep each receiver's Input as the canonical place throughout linking.
        model.linkObjectsCombiningPlaces(generator, Generator.P_OUTPUT, devices[0], ServingDevice.P_INPUT);
        for (int i = 0; i < devices.length; i++) {
            PetriSim next = devices[(i + 1) % devices.length];
            model.linkObjectsCombiningPlaces(devices[i], ServingDevice.P_OUTPUT, next, ServingDevice.P_INPUT);
        }
    }

    PetriObjModel getModel() {
        return model;
    }

    /** Record cumulative statistics at regular times, without restarting the model. */
    public void runWithObservations(double interval, Consumer<Observation> observer) {
        if (warmup != 0 || started || !Double.isFinite(interval) || interval <= 0 || observer == null)
            throw new IllegalArgumentException("Invalid observation settings");
        this.checkpointInterval = interval;
        this.nextCheckpoint = interval;
        this.observer = observer;
        run();
    }

    private Observation observation(double time) {
        long count = 0;
        double residenceSum = 0;
        for (PetriSim device : devices) {
            PartPlace completed = (PartPlace)
                    device.getNet().getListP()[ServingDevice.P_COMPLETED];
            for (Part part : completed.getParts()) {
                count++;
                residenceSum += part.getResidenceTime();
            }
        }
        double[] utilization = statistics.getCumulativeUtilizations();
        double meanBusy = 0;
        for (double u : utilization) meanBusy += u;
        return new Observation(time, count / time,
                count == 0 ? Double.NaN : residenceSum / count,
                meanBusy, utilization);
    }

    /** Run this initial marking once and return completion counts in device order. */
    public int[] run() {
        // TODO: rename
        if (started) {
            throw new IllegalStateException("Use a fresh conveyor model for each run");
        }
        started = true;
        model.go(duration);

        int[] completed = new int[devices.length];
        for (int i = 0; i < devices.length; i++) {
            completed[i] = devices[i].getNet().getListP()[ServingDevice.P_COMPLETED].getMark();
        }
        // Count departures in (warmup, duration], retaining full residence times.
        int[] observedCounts = new int[devices.length];
        List<Part> observedParts = new ArrayList<>();
        for (int i = 0; i < devices.length; i++) {
            PartPlace place = (PartPlace) devices[i].getNet().getListP()[ServingDevice.P_COMPLETED];
            for (Part part : place.getParts()) {
                if (part.getExitTime() > warmup && part.getExitTime() <= duration) {
                    observedCounts[i]++;
                    observedParts.add(part);
                }
            }
        }
        observedParts.sort(Comparator.comparingDouble(Part::getExitTime));
        statistics.finish(observedParts, observedCounts);
        finished = true;
        return completed;
    }
    public SimulationStatistics getStatistics() {
        if (!finished) throw new IllegalStateException("Run simulation first");
        return statistics;
    }

    /** Completed observations across all devices, ordered by exit time. */
    public List<Part> getCompletedParts() {
        List<Part> result = new ArrayList<>();
        for (PetriSim device : devices) {
            PartPlace completed = (PartPlace)
                    device.getNet().getListP()[ServingDevice.P_COMPLETED];
            result.addAll(completed.getParts());
        }
        result.sort(Comparator.comparingDouble(Part::getExitTime));
        return List.copyOf(result);
    }
}
