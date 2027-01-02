package codechicken.nei.recipe;

import codechicken.nei.Button;
import codechicken.nei.drawable.Drawable;
import codechicken.nei.theme.UIRecipeTexture;

public abstract class RecipeOptionButton extends Button {

    public static final int SIZE = 16;

    private final Drawable icon;
    private GuiRecipe<?> gui;
    private boolean available;

    protected RecipeOptionButton(Drawable icon) {
        this.icon = icon;
        this.w = SIZE;
        this.h = SIZE;
    }

    /**
     * Whether the button is shown for the given recipe screen. Called each time the panel rebuilds its list of buttons,
     * e.g. when the recipe handler changes.
     */
    protected boolean isAvailable(GuiRecipe<?> gui) {
        return true;
    }

    protected final GuiRecipe<?> getGui() {
        return this.gui;
    }

    public void bind(GuiRecipe<?> gui) {
        this.gui = gui;
        this.available = isAvailable(gui);
    }

    void unbind() {
        this.gui = null;
    }

    @Override
    public final boolean isVisible() {
        return this.available;
    }

    /**
     * Whether the button is drawn pressed, e.g. for an enabled toggle.
     */
    protected boolean isActive() {
        return false;
    }

    /**
     * Whether the button reacts to clicks. A disabled button is drawn dimmed and ignores clicks.
     */
    protected boolean isEnabled() {
        return true;
    }

    protected Drawable getIcon() {
        return this.icon;
    }

    @Override
    public void draw(int mx, int my) {
        UIRecipeTexture.BUTTON_OPTION
                .draw(this.x, this.y, this.w, this.h, getIcon(), isEnabled(), isActive(), contains(mx, my));
    }

    @Override
    public boolean handleClick(int mx, int my, int button) {
        return !isEnabled() || super.handleClick(mx, my, button);
    }

}
