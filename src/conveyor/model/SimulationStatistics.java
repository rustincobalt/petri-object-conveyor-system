package conveyor.model;

import conveyor.trackingpart.Part;
import lib.PetriObj.PetriSim;
import java.util.List;
import java.util.Arrays;

/** Statistics for one run. All occupancy statistics are time-weighted. */
public final class SimulationStatistics {
    private final double duration;
    private final double[] busyTime;
    private final double[] busyCountTime;
    private final double[] queueArea;
    private double observedTime;
    private int[] completed;
    private List<Part> parts;

    SimulationStatistics(int deviceCount, double duration) {
        this.duration = duration;
        busyTime = new double[deviceCount];
        busyCountTime = new double[deviceCount + 1];
        queueArea = new double[deviceCount];
    }

    void observe(double elapsed, PetriSim[] devices) {
        int busy = 0;
        for (int i = 0; i < devices.length; i++) {
            int active = devices[i].getNet().getListT()[ServingDevice.T_PROCESS].getBuffer();
            if (active < 0 || active > 1) throw new IllegalStateException("Invalid service buffer");
            busy += active;
            busyTime[i] += elapsed * active;
            queueArea[i] += elapsed * devices[i].getNet().getListP()[ServingDevice.P_CAPTURED].getMark();
        }
        busyCountTime[busy] += elapsed;
        observedTime += elapsed;
    }

    void finish(List<Part> parts, int[] completed) {
        if (Math.abs(observedTime - duration) > 1e-8 * Math.max(1, duration))
            throw new IllegalStateException("Incomplete observation interval");
        if (Arrays.stream(completed).asLongStream().sum() != parts.size())
            throw new IllegalStateException("Completion count mismatch");
        this.parts = List.copyOf(parts);
        this.completed = completed.clone();
    }

    public double getDuration() { return duration; }
    public int[] getCompletedCounts() { return completed.clone(); }
    public long getCompletedCount() { return parts.size(); }
    public double getThroughput() { return parts.size() / duration; }
    double[] getCumulativeUtilizations() {
        return Arrays.stream(busyTime).map(t -> t / observedTime).toArray();
    }
    public double[] getDeviceUtilizations() {
        return Arrays.stream(busyTime).map(t -> t / duration).toArray();
    }
    public double[] getMeanQueueLengths() {
        return Arrays.stream(queueArea).map(t -> t / duration).toArray();
    }
    /** Index k gives fraction of time exactly k devices were busy. */
    public double[] getBusyDeviceProbabilities() {
        return Arrays.stream(busyCountTime).map(t -> t / duration).toArray();
    }
    public double getMeanBusyDevices() {
        double mean = 0;
        for (int k = 0; k < busyCountTime.length; k++) mean += k * busyCountTime[k] / duration;
        return mean;
    }
    public double getBusyDeviceVariance() {
        double mean = getMeanBusyDevices(), variance = 0;
        for (int k = 0; k < busyCountTime.length; k++)
            variance += (k - mean) * (k - mean) * busyCountTime[k] / duration;
        return variance;
    }
    public List<Part> getCompletedParts() { return parts; }
    public double[] getResidenceTimes() {
        return parts.stream().mapToDouble(Part::getResidenceTime).toArray();
    }
    public double getMeanResidenceTime() {
        return parts.stream().mapToDouble(Part::getResidenceTime).average().orElse(Double.NaN);
    }
    /** Descriptive variance of completed observations (denominator n). */
    public double getResidenceTimeVariance() {
        double mean = getMeanResidenceTime();
        return parts.stream().mapToDouble(p -> {
            double d = p.getResidenceTime() - mean;
            return d * d;
        }).average().orElse(Double.NaN);
    }
    public double getResidenceTimeStdDev() { return Math.sqrt(getResidenceTimeVariance()); }
    public double getMinResidenceTime() {
        return parts.stream().mapToDouble(Part::getResidenceTime).min().orElse(Double.NaN);
    }
    public double getMaxResidenceTime() {
        return parts.stream().mapToDouble(Part::getResidenceTime).max().orElse(Double.NaN);
    }
}
