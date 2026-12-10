package conveyor.trackingpart;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import lib.PetriObj.PetriP;

public final class PartPlace extends PetriP {
    private final boolean partStorage;
    private final Deque<Part> parts = new ArrayDeque<>();

    public PartPlace(String name) {
        this(name, false);
    }

    public PartPlace(String name, boolean partStorage) {
        super(name, 0);
        this.partStorage = partStorage;
    }

    public boolean isPartStorage() { return partStorage; }

    void addPart(Part part) {
        parts.addLast(part);
        validate();
    }

    Part removePart() {
        Part part = parts.removeFirst();
        validate();
        return part;
    }

    public List<Part> getParts() {
        return List.copyOf(parts);
    }

    private void validate() {
        if (getMark() != parts.size()) {
            throw new IllegalStateException("Part marking mismatch: " + getName());
        }
    }

    @Override
    public PartPlace clone() throws CloneNotSupportedException {
        throw new CloneNotSupportedException("Construct a fresh conveyor model");
    }
}
