package conveyor.trackingpart;

import java.util.ArrayDeque;
import java.util.Deque;
import lib.PetriObj.PetriP;
import lib.PetriObj.PetriT;

/** Tracks unit physical-part arcs with FIFO-compatible completion order. */
public final class PartTransition extends PetriT {
    public static final int NONE = -1;
    private final int source;
    private final int destination;
    private final Deque<Part> parts = new ArrayDeque<>();

    public PartTransition(String name, double delay, int priority,
                          int source, int destination) {
        super(name, delay, priority);
        if (source < NONE || destination < 0) {
            throw new IllegalArgumentException("Invalid part endpoints");
        }
        this.source = source;
        this.destination = destination;
    }

    @Override
    public void actIn(PetriP[] places, double time) {
        int previousBuffer = getBuffer();
        super.actIn(places, time);
        if (getBuffer() > previousBuffer && source != NONE) {
            parts.addLast(((PartPlace) places[source]).removePart());
            validate();
        }
    }

    @Override
    public void actOut(PetriP[] places, double time) {
        int previousBuffer = getBuffer();
        super.actOut(places, time);
        if (getBuffer() == previousBuffer) return;

        Part part = source == NONE ? new Part(time) : parts.removeFirst();
        validate();
        PartPlace target = (PartPlace) places[destination];
        if (target.isPartStorage()) {
            part.setExitTime(time);
        }
        target.addPart(part);
    }

    private void validate() {
        if (source != NONE && parts.size() != getBuffer()) {
            throw new IllegalStateException("Part buffer mismatch: " + getName());
        }
    }

    @Override
    public PartTransition clone() throws CloneNotSupportedException {
        throw new CloneNotSupportedException("Construct a fresh conveyor model");
    }
}
