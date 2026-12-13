package codechicken.nei.recipe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import codechicken.nei.recipe.CraftRampThrottle.Tick;
import codechicken.nei.recipe.Recipe.RecipeId;

class CraftRampThrottleTest {

    private final CraftRampThrottle throttle = new CraftRampThrottle();
    private final RecipeId a = mock(RecipeId.class);
    private final RecipeId b = mock(RecipeId.class);
    private long now;

    private Tick tick(RecipeId id) {
        final Tick tick = this.throttle.next(id, this.now);
        this.now += tick.delayMs;
        return tick;
    }

    private Tick ramp(RecipeId id, int ticks) {
        Tick tick = null;
        for (int i = 0; i < ticks; i++) {
            tick = tick(id);
        }
        return tick;
    }

    @Test
    @DisplayName("first tick of a run waits a full tick")
    void firstTickWaitsFullTick() {
        assertEquals(CraftRampThrottle.TICK_MS, tick(this.a).delayMs);
    }

    @Test
    @DisplayName("first craft comes on the second tick")
    void firstCraftOnSecondTick() {
        assertEquals(0, tick(this.a).crafts);
        assertEquals(1, tick(this.a).crafts);
    }

    @Test
    @DisplayName("no more than two crafts per tick during the first second")
    void smoothStart() {
        for (int i = 0; i < 10; i++) {
            assertTrue(tick(this.a).crafts <= 2, "tick " + i);
        }
    }

    @Test
    @DisplayName("speed gain slows down near max rate")
    void easesInNearMaxRate() {
        final int[] perSecond = new int[9];
        for (int s = 0; s < perSecond.length; s++) {
            for (int i = 0; i < 10; i++) {
                perSecond[s] += tick(this.a).crafts;
            }
        }

        assertTrue(perSecond[4] - perSecond[3] > 10 * (perSecond[8] - perSecond[7]));
    }

    @Test
    @DisplayName("rate is capped at max rate")
    void rateCapped() {
        final int crafts = ramp(this.a, 1000).crafts;

        assertTrue(crafts >= 25 && crafts <= 26, "crafts " + crafts);
    }

    @Test
    @DisplayName("a long pause yields at most max batch")
    void batchCappedAfterLongPause() {
        ramp(this.a, 100);

        final Tick tick = this.throttle.next(this.a, this.now + 20_000);
        assertEquals(0, tick.delayMs);
        assertEquals(CraftRampThrottle.MAX_BATCH, tick.crafts);
    }

    @Test
    @DisplayName("recipe change halves the rate")
    void recipeChangeHalvesRate() {
        ramp(this.a, 1000);

        final int crafts = tick(this.b).crafts;
        assertTrue(crafts >= 12 && crafts <= 14, "crafts " + crafts);
    }

    @Test
    @DisplayName("delay counts from the previous tick start")
    void delayFromPreviousTickStart() {
        this.throttle.next(this.a, 0);

        assertEquals(50, this.throttle.next(this.a, 150).delayMs);
    }

    @Test
    @DisplayName("recipe change keeps counting the delay from the previous tick start")
    void delayAfterRecipeChange() {
        this.throttle.next(this.a, 0);

        assertEquals(50, this.throttle.next(this.b, 150).delayMs);
    }

    @Test
    @DisplayName("no delay after a tick that took longer than a tick")
    void noDelayAfterLongTick() {
        this.throttle.next(this.a, 0);

        assertEquals(0, this.throttle.next(this.a, 20_000).delayMs);
    }
}
