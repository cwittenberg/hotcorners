package app.hotcorners;

/** A monotonic, one-shot dwell timer. Remaining inside a corner never repeats it. */
public final class DwellTrigger {
    public interface Clock { long now(); }

    private final Clock clock;
    private long enteredAt;
    private boolean inside;
    private boolean fired;

    public DwellTrigger(Clock clock) {
        if (clock == null) throw new IllegalArgumentException("A clock is required");
        this.clock = clock;
    }

    public void enter() {
        if (!inside) {
            inside = true;
            fired = false;
            enteredAt = clock.now();
        }
    }

    public void exit() {
        inside = false;
        fired = false;
    }

    public boolean shouldFire(long dwellMs) {
        if (!inside || fired || elapsed() < Math.max(0L, dwellMs)) return false;
        fired = true;
        return true;
    }

    public float progress(long dwellMs) {
        if (!inside) return 0f;
        if (fired || dwellMs <= 0L) return 1f;
        return Math.min(1f, (float) elapsed() / dwellMs);
    }

    public boolean isInside() { return inside; }

    private long elapsed() { return Math.max(0L, clock.now() - enteredAt); }
}
