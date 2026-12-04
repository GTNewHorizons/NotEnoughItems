package codechicken.nei.recipe;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import codechicken.nei.NEIServerUtils;
import codechicken.nei.PositionedStack;
import codechicken.nei.api.IRecipeFilter;
import codechicken.nei.api.IRecipeOutputMatcher;
import codechicken.nei.util.NBTHelper;

public final class RecipeOutputMatcher implements IRecipeSorter {

    private static final List<IRecipeOutputMatcher.Provider> providers = new CopyOnWriteArrayList<>();

    public static void register(IRecipeOutputMatcher.Provider provider) {
        providers.add(Objects.requireNonNull(provider));
    }

    private final IRecipeOutputMatcher strategy;

    private RecipeOutputMatcher(IRecipeOutputMatcher strategy) {
        this.strategy = strategy;
    }

    static RecipeOutputMatcher forQuery(ItemStack queryStack) {
        if (queryStack == null || !queryStack.hasTagCompound()
                || queryStack.getTagCompound().hasNoTags()
                || StackInfo.isFluidDisplayItem(queryStack)) {
            return null;
        }
        for (int i = providers.size() - 1; i >= 0; i--) {
            final IRecipeOutputMatcher matched = providers.get(i).create(queryStack);
            if (matched == IRecipeOutputMatcher.NONE) {
                return null;
            }
            if (matched != null) {
                return new RecipeOutputMatcher(matched);
            }
        }
        return new RecipeOutputMatcher(new DefaultNbtMatcher(queryStack));
    }

    @Override
    public Ranking getRanking(IRecipeHandler handler) {
        int numRecipes = handler.numRecipes();
        if (numRecipes <= 1) {
            return null;
        }
        return () -> {
            int[] ranks = new int[numRecipes];
            boolean hasDifference = false;

            for (int i = 0; i < numRecipes; i++) {
                ranks[i] = -scoreRecipe(handler, i);
                hasDifference |= ranks[i] != ranks[0];
            }

            return hasDifference ? recipeIndex -> ranks[recipeIndex] : null;
        };
    }

    boolean isFavoriteMismatch(ItemStack favoriteResult) {
        return this.strategy.isFavoriteMismatch(favoriteResult);
    }

    private int scoreRecipe(IRecipeHandler handler, int recipeIndex) {
        int bestScore = 0;
        for (PositionedStack pStack : handler.getResultStacks(recipeIndex)) {
            for (ItemStack candidate : pStack.items) {
                final int score = this.strategy.score(candidate);
                if (score > bestScore) {
                    bestScore = score;
                }
            }
        }
        return bestScore;
    }

    int findBestHandlerIndex(List<? extends IRecipeHandler> handlers) {
        if (handlers.size() <= 1) {
            return 0;
        }

        final IRecipeFilter filter = GuiRecipe.getRecipeListFilter();
        int bestIndex = 0;
        int bestScore = 0;

        for (int handlerIdx = 0; handlerIdx < handlers.size(); handlerIdx++) {
            final IRecipeHandler handler = handlers.get(handlerIdx);
            final boolean applyFilter = filter != null && handler instanceof TemplateRecipeHandler;

            for (int recipeIdx = 0, numRecipes = handler.numRecipes(); recipeIdx < numRecipes; recipeIdx++) {
                if (applyFilter && !filter.matches(handler, recipeIdx)) {
                    continue;
                }
                final int score = scoreRecipe(handler, recipeIdx);
                if (score > bestScore) {
                    bestScore = score;
                    bestIndex = handlerIdx;
                }
            }
        }

        return bestIndex;
    }

    private static final class DefaultNbtMatcher implements IRecipeOutputMatcher {

        private final ItemStack queryStack;

        private DefaultNbtMatcher(ItemStack queryStack) {
            this.queryStack = queryStack;
        }

        @Override
        public int score(ItemStack recipeOutput) {
            if (!NEIServerUtils.areStacksSameTypeCrafting(recipeOutput, this.queryStack)) {
                return 0;
            }
            final NBTTagCompound outTag = recipeOutput.getTagCompound();
            if (outTag == null || outTag.hasNoTags()) {
                return 0;
            }
            if (ItemStack.areItemStackTagsEqual(recipeOutput, this.queryStack)) {
                return recipeOutput.getItemDamage() == this.queryStack.getItemDamage() ? 3 : 2;
            }
            return NBTHelper.matchTag(outTag, this.queryStack.getTagCompound()) ? 1 : 0;
        }
    }
}
