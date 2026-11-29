package codechicken.nei.recipe;

import java.util.function.IntUnaryOperator;

public interface IRecipeSorter {

    /**
     * Called on the main thread, the place to read the gui, inventory and other game state. Returns null when the
     * sorter is not active.
     */
    Ranking getRanking(IRecipeHandler handler);

    interface Ranking {

        /**
         * Called on a background thread, must not touch game state. Returns the rank of a recipe index or null to skip
         * sorting.
         */
        IntUnaryOperator compute();

        /**
         * Called on the main thread after {@link #compute()} to correct its result with game state.
         */
        default IntUnaryOperator finish(IntUnaryOperator ranking) {
            return ranking;
        }
    }

}
