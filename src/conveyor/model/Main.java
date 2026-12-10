package conveyor.model;

import java.util.Arrays;

public final class Main {
    private static final int DEVICE_COUNT = 5;
    private static final double SIMULATION_DURATION = 60.0;

    public static void main(String[] args) {
        ConveyorModel model = new ConveyorModel(new int[DEVICE_COUNT], SIMULATION_DURATION);
        model.run();
        SimulationStatistics s = model.getStatistics();
        System.out.printf("Completed: %d; throughput: %.4f parts/min%n", s.getCompletedCount(), s.getThroughput());
        System.out.printf("Residence time: mean %.4f, variance %.4f, SD %.4f, min %.4f, max %.4f%n",
                s.getMeanResidenceTime(), s.getResidenceTimeVariance(), s.getResidenceTimeStdDev(),
                s.getMinResidenceTime(), s.getMaxResidenceTime());
        System.out.println("Device completion counts: " + Arrays.toString(s.getCompletedCounts()));
        System.out.println("Device utilizations: " + Arrays.toString(s.getDeviceUtilizations()));
        System.out.println("Mean queue lengths: " + Arrays.toString(s.getMeanQueueLengths()));
        System.out.println("Busy device probabilities (0..N): " + Arrays.toString(s.getBusyDeviceProbabilities()));
        System.out.printf("Busy devices: mean %.4f, variance %.4f%n", s.getMeanBusyDevices(), s.getBusyDeviceVariance());
    }
}
