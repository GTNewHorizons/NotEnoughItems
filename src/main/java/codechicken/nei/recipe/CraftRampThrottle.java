package codechicken.nei.recipe;

import java.util.Objects;

import codechicken.nei.recipe.Recipe.RecipeId;

/**
 * Speed ramp for auto-crafting. The craft rate (crafts per second) follows a logistic curve from {@link #START_RATE} to
 * {@link #MAX_RATE}: it grows fast at first and eases in near the cap. Every tick crafts what the rate has accumulated
 * since the previous tick, so the speed rises without steps. Momentum is kept across recipes within one run: switching
 * recipe halves the rate. The delay counts from the previous tick start, so a craft call that already took a full tick
 * (e.g. a machine) adds no pause. Pure logic; does not sleep.
 */
public class CraftRampThrottle {

    public static final long TICK_MS = 100L;
    public static final double START_RATE = 8D;
    public static final double GROWTH = 1D; // logistic growth rate, per second
    public static final double MAX_RATE = 256D;
    public static final int MAX_BATCH = 64;

    public static final Tick INSTANT = new Tick(0, MAX_BATCH);

    /** Delay to wait before a tick, and how many crafts that tick covers (may be 0). */
    public static final class Tick {

        public final long delayMs;
        public final int crafts;

        Tick(long delayMs, int crafts) {
            this.delayMs = delayMs;
            this.crafts = crafts;
        }
    }

    private RecipeId current;
    private double rate = START_RATE;
    private double accumulated;
    private long lastTickAt;

    public Tick next(RecipeId id, long nowMs) {
        final boolean first = this.current == null;
        final long delay = first ? TICK_MS : Math.max(0, this.lastTickAt + TICK_MS - nowMs);
        final double seconds = (first ? TICK_MS : nowMs + delay - this.lastTickAt) / 1000D;

        if (!first && !Objects.equals(id, this.current)) {
            this.rate = Math.max(START_RATE, this.rate / 2);
        }

        this.current = id;
        this.lastTickAt = nowMs + delay;
        this.accumulated += this.rate * seconds;
        this.rate = MAX_RATE / (1 + (MAX_RATE / this.rate - 1) * Math.exp(-GROWTH * seconds));

        final double whole = Math.floor(this.accumulated);
        this.accumulated -= whole;
        return new Tick(delay, (int) Math.min(MAX_BATCH, whole));
    }
}
