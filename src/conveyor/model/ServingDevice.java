package conveyor.model;

import conveyor.trackingpart.PartPlace;
import conveyor.trackingpart.PartTransition;

import lib.PetriObj.ArcIn;
import lib.PetriObj.ArcOut;
import lib.PetriObj.PetriNet;
import lib.PetriObj.PetriP;
import lib.PetriObj.PetriT;

public final class ServingDevice {
    static final int P_INPUT = 0;
    static final int P_OUTPUT = 1;
    static final int P_CAPTURED = 2;
    static final int P_COMPLETED = 5;
    static final int T_PROCESS = 1;
    static final double DEFAULT_MEAN_SERVICE_TIME = 1.0;
    private final PetriNet net;

    public ServingDevice(int bufferCapacity, double conveyorDelay) {
        this(bufferCapacity, conveyorDelay, DEFAULT_MEAN_SERVICE_TIME);
    }

    public ServingDevice(int bufferCapacity, double conveyorDelay, double meanServiceTime) {
        if (!Double.isFinite(meanServiceTime) || meanServiceTime <= 0.0) {
            throw new IllegalArgumentException("Mean service time must be finite and positive");
        }
        if (bufferCapacity < 0 || bufferCapacity == Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Buffer capacity must allow Q + 1 tokens");
        }
        if (!Double.isFinite(conveyorDelay) || conveyorDelay <= 0.0) {
            throw new IllegalArgumentException("Conveyor delay must be finite and positive");
        }

        PetriP input = new PartPlace("Input");
        PetriP output = new PartPlace("Output");
        PetriP captured = new PartPlace("Захоплені деталі");
        PetriP canCapture = new PetriP("Можливість захоплення", bufferCapacity + 1);
        PetriP idleDevice = new PetriP("Пристрій вільний", 1);
        PetriP completed = new PartPlace("Оброблені деталі", true);
        PetriP[] places = {input, output, captured, canCapture, idleDevice, completed};
        for (int i = 0; i < places.length; i++) {
            places[i].setNumber(i);
        }

        PetriT capture = new PartTransition("Захопити деталь", 0.0, 1, P_INPUT, P_CAPTURED);
        PetriT process = new PartTransition("Обробити деталь", meanServiceTime, 0, P_CAPTURED, P_COMPLETED);
        process.setDistribution("exp", meanServiceTime);
        PetriT move = new PartTransition("Рух конвеєром", conveyorDelay, 0, P_INPUT, P_OUTPUT);
        PetriT[] transitions = {capture, process, move};
        for (int i = 0; i < transitions.length; i++) {
            transitions[i].setNumber(i);
        }

        ArcIn[] inputs = {
            new ArcIn(input, capture), new ArcIn(canCapture, capture),
            new ArcIn(captured, process), new ArcIn(idleDevice, process),
            new ArcIn(input, move)
        };
        ArcOut[] outputs = {
            new ArcOut(capture, captured, 1),
            new ArcOut(process, idleDevice, 1), new ArcOut(process, canCapture, 1),
            new ArcOut(process, completed, 1), new ArcOut(move, output, 1)
        };
        net = new PetriNet("Serving Device", places, transitions, inputs, outputs);
    }

    public PetriNet getNet() {
        return net;
    }
}
