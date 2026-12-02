package codechicken.nei.api;

import net.minecraft.item.ItemStack;

/**
 * Matches and scores recipe outputs for a queried {@link ItemStack}.
 */
public interface IRecipeOutputMatcher {

    /** Claim the item without sorting (skips the default matcher). */
    IRecipeOutputMatcher NONE = recipeOutput -> 0;

    /**
     * Scores how closely {@code recipeOutput} matches the queried item.
     *
     * @param recipeOutput candidate recipe output
     * @return priority score; higher sorts first, {@code <= 0} means no match
     */
    int score(ItemStack recipeOutput);

    default boolean isFavoriteMismatch(ItemStack favoriteResult) {
        return false;
    }

    @FunctionalInterface
    interface Provider {

        IRecipeOutputMatcher create(ItemStack queryStack);
    }
}
