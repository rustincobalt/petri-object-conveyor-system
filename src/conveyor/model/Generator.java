package conveyor.model;

import conveyor.trackingpart.PartPlace;
import conveyor.trackingpart.PartTransition;

import lib.PetriObj.ArcIn;
import lib.PetriObj.ArcOut;
import lib.PetriObj.PetriNet;
import lib.PetriObj.PetriP;
import lib.PetriObj.PetriT;

public final class Generator {
    static final double DEFAULT_ARRIVAL_INTERVAL = 0.25;
    static final int P_OUTPUT = 1;
    private final PetriNet net;

    public Generator() {
        this(DEFAULT_ARRIVAL_INTERVAL);
    }

    public Generator(double arrivalInterval) {
        if (!Double.isFinite(arrivalInterval) || arrivalInterval <= 0.0) {
            throw new IllegalArgumentException("Arrival interval must be finite and positive");
        }
        PetriP control = new PetriP("Може надійти", 1);
        PetriP output = new PartPlace("Output");
        PetriT arrival = new PartTransition("Надходження", arrivalInterval, 1, PartTransition.NONE, P_OUTPUT);
        control.setNumber(0);
        output.setNumber(P_OUTPUT);
        arrival.setNumber(0);

        net = new PetriNet("Generator",
                new PetriP[]{control, output},
                new PetriT[]{arrival},
                new ArcIn[]{new ArcIn(control, arrival)},
                new ArcOut[]{new ArcOut(arrival, control, 1), new ArcOut(arrival, output, 1)});
    }

    public PetriNet getNet() {
        return net;
    }
}
