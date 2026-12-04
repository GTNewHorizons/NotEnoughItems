package codechicken.nei.recipe;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntConsumer;
import java.util.function.IntUnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import codechicken.nei.BookmarkContainerInfo;
import codechicken.nei.FavoriteRecipes;
import codechicken.nei.ItemList;
import codechicken.nei.ItemStackAmount;
import codechicken.nei.NEIClientConfig;
import codechicken.nei.NEIClientUtils;
import codechicken.nei.NEIServerUtils;
import codechicken.nei.PositionedStack;
import codechicken.nei.api.IBookmarkContainerHandler;
import codechicken.nei.recipe.IRecipeSorter.Ranking;
import codechicken.nei.recipe.Recipe.RecipeId;
import codechicken.nei.theme.UIRecipeTexture;

public final class RecipeSorting {

    private static final class FavoritesSorter extends RecipeSorterButton {

        FavoritesSorter() {
            super(UIRecipeTexture.SORT_FAVORITES, "favorites");
        }

        @Override
        protected boolean isAvailable(GuiRecipe<?> gui) {
            return NEIClientConfig.favoritesEnabled() && gui.getHandlerInfo().getShowFavoritesButton();
        }

        @Override
        protected Ranking createActiveRanking(IRecipeHandler handler) {
            final String handlerName = GuiRecipeTab.getHandlerInfo(handler).getHandlerName();
            final List<RecipeId> favoriteIds = FavoriteRecipes
                    .findManualRecipeIds(recipeId -> recipeId.getHandlerName().equals(handlerName));

            if (favoriteIds.isEmpty()) {
                return null;
            }

            return () -> {
                final List<ItemStack> results = new ArrayList<>();

                for (RecipeId recipeId : favoriteIds) {
                    if (recipeId.getResult() != null) {
                        results.add(recipeId.getResult());
                    }
                }

                final int[] ranks = new int[handler.numRecipes()];

                if (!forEachParallel(
                        ranks.length,
                        recipeIndex -> ranks[recipeIndex] = containsAnyStack(
                                handler.getResultStacks(recipeIndex),
                                results) ? 0 : 1)) {
                    return null;
                }

                for (int recipeIndex = 0; recipeIndex < ranks.length; recipeIndex++) {
                    if (ranks[recipeIndex] == 0 && !isFavorite(handler, recipeIndex, favoriteIds)) {
                        ranks[recipeIndex] = 1;
                    }
                }

                return recipeIndex -> ranks[recipeIndex];
            };
        }

        private static boolean isFavorite(IRecipeHandler handler, int recipeIndex, List<RecipeId> favoriteIds) {
            final List<PositionedStack> ingredients = handler.getIngredientStacks(recipeIndex);

            return favoriteIds.stream().anyMatch(recipeId -> recipeId.equalsIngredients(ingredients))
                    && favoriteIds.contains(Recipe.of(handler, recipeIndex).getRecipeId());
        }

        private static boolean containsAnyStack(List<PositionedStack> stacks, List<ItemStack> results) {
            for (PositionedStack pStack : stacks) {
                for (ItemStack stack : pStack.items) {
                    for (ItemStack result : results) {
                        if (NEIServerUtils.areStacksSameTypeCrafting(stack, result)) {
                            return true;
                        }
                    }
                }
            }

            return false;
        }
    }

    private static final class CraftableSorter extends RecipeSorterButton {

        private static final int NOTHING_FOUND = Integer.MAX_VALUE;

        CraftableSorter() {
            super(UIRecipeTexture.SORT_CRAFTABLE, "craftable");
        }

        @Override
        protected boolean isAvailable(GuiRecipe<?> gui) {
            return gui.firstGui != null && gui.getHandlerInfo().getShowOverlayButton();
        }

        @Override
        protected Ranking createActiveRanking(IRecipeHandler handler) {
            final GuiContainer gui = getGui().firstGui;

            if (RecipeHandlerRef.of(handler, 0).getOverlayHandler(gui) == null) {
                return null;
            }

            final ItemStackAmount available = getAvailableItems(gui);
            final int[] ranks = new int[handler.numRecipes()];

            return new Ranking() {

                @Override
                public IntUnaryOperator compute() {
                    final Map<Item, List<ItemStack>> inventory = available.groupByItem();

                    if (!forEachParallel(
                            ranks.length,
                            recipeIndex -> ranks[recipeIndex] = getRank(handler, recipeIndex, inventory))) {
                        return null;
                    }

                    return recipeIndex -> ranks[recipeIndex];
                }

                @Override
                public IntUnaryOperator finish(IntUnaryOperator ranking) {
                    for (int recipeIndex = 0; recipeIndex < ranks.length; recipeIndex++) {
                        if (ranks[recipeIndex] == 0
                                && !RecipeHandlerRef.of(handler, recipeIndex).canFillCraftingGrid(gui)) {
                            ranks[recipeIndex] = NOTHING_FOUND;
                        }
                    }

                    return ranking;
                }
            };
        }

        private static int getRank(IRecipeHandler handler, int recipeIndex, Map<Item, List<ItemStack>> inventory) {
            final List<PositionedStack> ingredients = handler.getIngredientStacks(recipeIndex);

            if (ingredients.isEmpty()) {
                return NOTHING_FOUND;
            }

            final int missing = NEIClientUtils.countMissingIngredients(ingredients, inventory, ingredients.size());

            if (missing == 0) {
                return 0;
            }

            return NOTHING_FOUND - (ingredients.size() - missing);
        }

        private static ItemStackAmount getAvailableItems(GuiContainer gui) {
            final IBookmarkContainerHandler handler = BookmarkContainerInfo.getBookmarkContainerHandler(gui);

            if (handler == null) {
                return ItemStackAmount.of(gui);
            }

            final ItemStackAmount items = ItemStackAmount.of(handler.getStorageStacks(gui));
            items.addAll(Arrays.asList(gui.mc.thePlayer.inventory.mainInventory));
            return items;
        }
    }

    private static final List<IRecipeSorter> sorters = new ArrayList<>();
    private static final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        final Thread thread = new Thread(runnable, "NEI Recipe Sorting");
        thread.setDaemon(true);
        return thread;
    });

    private RecipeSorting() {}

    public static void load() {
        GuiRecipeOptions.registerButton(new FavoritesSorter());
        GuiRecipeOptions.registerButton(new CraftableSorter());
    }

    public static void register(IRecipeSorter sorter) {
        sorters.add(sorter);
    }

    private static boolean forEachParallel(int size, IntConsumer action) {
        try {
            ItemList.forkJoinPool.submit(() -> IntStream.range(0, size).parallel().forEach(action)).get();
            return true;
        } catch (InterruptedException | ExecutionException e) {
            e.printStackTrace();
            return false;
        }
    }

    static <T> Future<T> submit(Callable<T> task) {
        return executor.submit(task);
    }

    static List<Ranking> getRankings(IRecipeHandler handler, List<IRecipeSorter> buttonSorters) {
        final List<IRecipeSorter> activeSorters = new ArrayList<>(buttonSorters);
        activeSorters.addAll(sorters);

        final List<Ranking> rankings = new ArrayList<>(activeSorters.size());

        for (IRecipeSorter sorter : activeSorters) {
            final Ranking ranking = sorter.getRanking(handler);

            if (ranking != null) {
                rankings.add(ranking);
            }
        }

        return rankings;
    }

    static List<IntUnaryOperator> compute(List<Ranking> rankings) {
        final List<IntUnaryOperator> computed = new ArrayList<>(rankings.size());

        for (Ranking ranking : rankings) {
            computed.add(ranking.compute());
        }

        return computed;
    }

    static List<Integer> sort(List<Integer> items, IntUnaryOperator recipeOf, List<Ranking> rankings,
            List<IntUnaryOperator> computed) {
        final List<int[]> ranks = new ArrayList<>(rankings.size());

        for (int index = 0; index < rankings.size(); index++) {
            final IntUnaryOperator ranking = computed.get(index) != null
                    ? rankings.get(index).finish(computed.get(index))
                    : null;

            if (ranking != null) {
                final int[] sorterRanks = new int[items.size()];

                for (int i = 0; i < sorterRanks.length; i++) {
                    sorterRanks[i] = ranking.applyAsInt(recipeOf.applyAsInt(items.get(i)));
                }

                ranks.add(sorterRanks);
            }
        }

        if (ranks.isEmpty()) {
            return items;
        }

        final List<Integer> order = IntStream.range(0, items.size()).boxed().collect(Collectors.toList());

        order.sort((a, b) -> {

            for (int[] sorterRanks : ranks) {
                final int result = Integer.compare(sorterRanks[a], sorterRanks[b]);

                if (result != 0) {
                    return result;
                }
            }

            return 0;
        });

        final List<Integer> sorted = new ArrayList<>(items.size());

        for (int i : order) {
            sorted.add(items.get(i));
        }

        return sorted;
    }

}
