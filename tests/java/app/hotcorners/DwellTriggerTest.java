package app.hotcorners;

/** Run with javac/java; no Android device or testing library is required. */
public final class DwellTriggerTest {
    private static final class FakeClock implements DwellTrigger.Clock {
        long time;
        @Override public long now() { return time; }
    }

    public static void main(String[] args) {
        FakeClock clock = new FakeClock();
        DwellTrigger timer = new DwellTrigger(clock);
        check(!timer.shouldFire(600), "An inactive corner must not fire");
        check(timer.progress(600) == 0f, "Inactive progress must be zero");

        timer.enter();
        clock.time = 599;
        check(!timer.shouldFire(600), "A brief visit must not fire");
        clock.time = 600;
        check(timer.shouldFire(600), "A completed dwell must fire");
        clock.time = 60_000;
        check(!timer.shouldFire(600), "A stationary pointer must never repeat");
        check(timer.progress(600) == 1f, "Completed progress must stay bounded");

        timer.exit();
        timer.enter();
        clock.time += 300;
        timer.enter(); // More hover moves must not restart the dwell.
        check(timer.progress(600) == 0.5f, "Hover moves must preserve elapsed time");
        clock.time += 300;
        check(timer.shouldFire(600), "Hover moves must not postpone activation");

        timer.exit();
        timer.enter();
        clock.time += 599;
        timer.exit();
        clock.time += 2000;
        check(!timer.shouldFire(600), "Leaving a corner must cancel pending activation");
        timer.enter();
        check(!timer.shouldFire(600), "Reentry must start a fresh dwell");
        clock.time += 600;
        check(timer.shouldFire(600), "Reentry must activate after a full dwell");

        timer.exit();
        timer.enter();
        clock.time -= 100;
        check(!timer.shouldFire(600), "A clock moving backwards must not trigger");
        check(timer.progress(600) == 0f, "Negative elapsed time must be clamped");
        timer.exit();
        timer.enter();
        check(timer.shouldFire(0), "A zero-duration dwell must be safe");
        check(!timer.shouldFire(0), "A zero-duration dwell must also be one-shot");
        System.out.println("DwellTrigger: 15 behavioral assertions passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
