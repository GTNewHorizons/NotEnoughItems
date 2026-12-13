package codechicken.nei.recipe;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import codechicken.nei.ItemList;
import codechicken.nei.api.IRecipeFilter;
import codechicken.nei.filter.AllMultiRecipeFilter;
import codechicken.nei.recipe.IRecipeSorter.Ranking;

class SearchRecipeHandler<H extends IRecipeHandler> {

    private static final long OPTIONS_WAIT_MILLIS = 50;

    public H original;

    private List<Integer> filteredRecipes;

    private volatile List<Integer> optionRecipes;
    private volatile List<Integer> searchRecipes;

    private volatile int searchVersion;
    private Future<Runnable> pendingOptions;

    public SearchRecipeHandler(H handler, IRecipeFilter filter) {
        this.original = handler;

        if (this.original.numRecipes() == 0) {
            this.filteredRecipes = Collections.emptyList();
        } else {
            final Stream<Integer> items = IntStream.range(0, this.original.numRecipes()).boxed();

            if (filter == null || !this.searchingAvailable()) {
                this.filteredRecipes = items.collect(Collectors.toList());
            } else {
                this.filteredRecipes = items.filter(recipe -> mathRecipe(this.original, recipe, filter))
                        .collect(Collectors.toList());
            }
        }
    }

    protected static boolean mathRecipe(IRecipeHandler handler, int recipeIndex, IRecipeFilter filter) {
        return filter.matches(handler, recipeIndex);
    }

    public boolean searchingAvailable() {
        return SearchRecipeHandler.searchingAvailable(this.original);
    }

    private static boolean searchingAvailable(IRecipeHandler handler) {
        return handler instanceof TemplateRecipeHandler;
    }

    public static int findFirst(IRecipeHandler handler, IntPredicate predicate) {
        final IRecipeFilter filter = searchingAvailable(handler) ? GuiRecipe.getRecipeListFilter() : null;

        for (int recipeIndex = 0; recipeIndex < handler.numRecipes(); recipeIndex++) {
            if ((filter == null || mathRecipe(handler, recipeIndex, filter)) && predicate.test(recipeIndex)) {
                return recipeIndex;
            }
        }

        return -1;
    }

    public List<Integer> getSearchResult(List<Integer> base, IRecipeFilter filter) {

        if (this.filteredRecipes.isEmpty() || !this.searchingAvailable()) {
            return null;
        }

        final List<Integer> positions = base != null ? base : allPositions();

        try {
            return ItemList.forkJoinPool.submit(
                    () -> positions.parallelStream()
                            .filter(position -> mathRecipe(this.original, this.filteredRecipes.get(position), filter))
                            .collect(Collectors.toList()))
                    .get();
        } catch (InterruptedException | ExecutionException e) {
            e.printStackTrace();
        }

        return null;
    }

    private List<Integer> allPositions() {
        return IntStream.range(0, this.filteredRecipes.size()).boxed().collect(Collectors.toList());
    }

    public List<Integer> getOptionRecipes() {
        return this.optionRecipes;
    }

    public void applyOptions(List<IRecipeFilter> filters, List<IRecipeSorter> sorters, Supplier<IRecipeFilter> search) {
        final List<Ranking> rankings = RecipeSorting.getRankings(this.original, sorters);

        if (this.pendingOptions != null) {
            this.pendingOptions.cancel(false);
        }

        this.pendingOptions = RecipeSorting.submit(() -> {
            final List<Integer> filtered = filters.isEmpty() ? null
                    : getSearchResult(null, new AllMultiRecipeFilter(filters));
            final List<IntUnaryOperator> computed = RecipeSorting.compute(rankings);

            return () -> setOptionRecipes(filtered, rankings, computed, search.get());
        });

        try {
            this.pendingOptions.get(OPTIONS_WAIT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException | ExecutionException | TimeoutException ignored) {}

        updateOptions();
    }

    public void updateOptions() {
        final Future<Runnable> pending = this.pendingOptions;

        if (pending == null || !pending.isDone()) return;

        this.pendingOptions = null;

        try {
            pending.get().run();
        } catch (InterruptedException | ExecutionException e) {
            e.printStackTrace();
        }
    }

    private synchronized void setOptionRecipes(List<Integer> filtered, List<Ranking> rankings,
            List<IntUnaryOperator> computed, IRecipeFilter search) {
        final List<Integer> positions = filtered != null ? filtered : allPositions();
        final List<Integer> sorted = RecipeSorting.sort(positions, this.filteredRecipes::get, rankings, computed);

        this.optionRecipes = sorted != positions || filtered != null ? sorted : null;
        this.searchRecipes = search != null ? getSearchResult(this.optionRecipes, search) : null;
        this.searchVersion++;
    }

    public synchronized void setSearchIndices(List<Integer> base, List<Integer> searchRecipes) {
        if (base != this.optionRecipes || Objects.equals(this.searchRecipes, searchRecipes)) return;
        this.searchRecipes = searchRecipes;
        this.searchVersion++;
    }

    private List<Integer> getActiveRecipes() {
        final List<Integer> search = this.searchRecipes;
        return search != null ? search : this.optionRecipes;
    }

    public int getSearchVersion() {
        return this.searchVersion;
    }

    public List<Integer> getFilteredRecipes() {
        final List<Integer> active = getActiveRecipes();

        if (active == null) {
            return this.filteredRecipes;
        }

        final List<Integer> resolved = new ArrayList<>(active.size());

        for (int idx : active) {
            resolved.add(this.filteredRecipes.get(idx));
        }

        return resolved;
    }

    public int ref(int index) {
        final List<Integer> active = getActiveRecipes();

        if (active != null) {
            index = active.get(index);
        }

        return this.filteredRecipes.get(index);
    }

    public int numRecipes() {
        final List<Integer> active = getActiveRecipes();
        return active != null ? active.size() : this.filteredRecipes.size();
    }

}
