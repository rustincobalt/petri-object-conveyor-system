package conveyor.trackingpart;

/** A physical part; exitTime is NaN until processing finishes. */
public final class Part {
    private final double arrivalTime;
    private double exitTime = Double.NaN;

    public Part(double arrivalTime) {
        this.arrivalTime = arrivalTime;
    }

    public double getArrivalTime() { return arrivalTime; }
    public double getExitTime() { return exitTime; }
    public double getResidenceTime() { return exitTime - arrivalTime; }

    void setExitTime(double time) {
        if (!Double.isNaN(exitTime) || !Double.isFinite(time) || time < arrivalTime) {
            throw new IllegalStateException("Invalid part completion");
        }
        exitTime = time;
    }
}
