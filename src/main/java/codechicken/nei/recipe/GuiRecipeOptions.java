package codechicken.nei.recipe;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.lwjgl.opengl.GL11;

import codechicken.nei.NEIClientConfig;
import codechicken.nei.NEIServerUtils;
import codechicken.nei.Widget;
import codechicken.nei.WidgetContainer;
import codechicken.nei.api.IRecipeFilter;
import codechicken.nei.theme.UIRecipeTexture;

public class GuiRecipeOptions extends WidgetContainer {

    private static final int PADDING = 5;
    private static final int WINDOW_PADDING = 2;
    private static final int GAP = 2;

    private static final List<RecipeOptionButton> registeredButtons = new ArrayList<>();
    private static int version = 0;

    private final GuiRecipe<?> gui;
    private List<IRecipeSorter> sorters = Collections.emptyList();
    private List<IRecipeFilter> filters = Collections.emptyList();
    private int availableHeight = 0;

    public static void registerButton(RecipeOptionButton button) {
        registeredButtons.add(button);
    }

    public static void clearGuiReferences() {
        for (final RecipeOptionButton button : registeredButtons) {
            button.unbind();
        }
    }

    public static void invalidate() {
        version++;
    }

    static int getVersion() {
        return version;
    }

    public GuiRecipeOptions(GuiRecipe<?> gui) {
        this.gui = gui;
    }

    public void setAvailableHeight(int height) {
        if (this.availableHeight != height) {
            this.availableHeight = height;
            layoutButtons();
        }
    }

    public void place(int x, int y) {
        if (x != this.x || y != this.y) {
            this.x = x;
            this.y = y;
            layoutButtons();
        }
    }

    @Override
    public boolean isVisible() {
        return !this.widgets.isEmpty();
    }

    public List<IRecipeSorter> getSorters() {
        return this.sorters;
    }

    public List<IRecipeFilter> getFilters() {
        return this.filters;
    }

    public void refresh() {
        final List<IRecipeSorter> sorters = new ArrayList<>();
        final List<IRecipeFilter> filters = new ArrayList<>();
        this.widgets.clear();

        for (RecipeOptionButton button : NEIClientConfig.isRecipeOptionsEnabled() ? registeredButtons
                : Collections.<RecipeOptionButton>emptyList()) {
            button.bind(this.gui);

            if (!button.isVisible()) continue;

            this.widgets.add(button);

            if (button instanceof IRecipeSorter sorter) {
                sorters.add(sorter);
            }

            if (button instanceof IRecipeFilter filter) {
                filters.add(filter);
            }
        }

        if (!sorters.equals(this.sorters) || !filters.equals(this.filters)) {
            this.sorters = Collections.unmodifiableList(sorters);
            this.filters = Collections.unmodifiableList(filters);
            invalidate();
        }

        layoutButtons();
    }

    private void layoutButtons() {
        final int count = this.widgets.size();

        if (count == 0) {
            this.w = 0;
            this.h = 0;
            return;
        }

        final int step = RecipeOptionButton.SIZE + GAP;
        final int maxRows = Math.max(1, (this.availableHeight - PADDING * 2 + GAP) / step);
        final int columns = NEIServerUtils.divideCeil(count, maxRows);
        final int rows = NEIServerUtils.divideCeil(count, columns);

        this.w = WINDOW_PADDING + PADDING + columns * step - GAP;
        this.h = PADDING * 2 + rows * step - GAP;

        for (int index = 0; index < count; index++) {
            final Widget button = this.widgets.get(index);
            button.x = this.x + WINDOW_PADDING + (index / rows) * step;
            button.y = this.y + PADDING + (index % rows) * step;
        }
    }

    @Override
    public void draw(int mx, int my) {
        GL11.glColor4f(1, 1, 1, 1);
        (this.h < this.availableHeight ? UIRecipeTexture.OPTIONS_TAB_JOINED : UIRecipeTexture.OPTIONS_TAB)
                .draw(this.x, this.y, this.w, this.h);

        super.draw(mx, my);
    }

}
