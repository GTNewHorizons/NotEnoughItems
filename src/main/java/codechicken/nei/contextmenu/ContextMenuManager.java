package codechicken.nei.contextmenu;

import java.awt.Point;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import codechicken.lib.gui.GuiDraw;
import codechicken.lib.vec.Rectangle4i;
import codechicken.nei.ItemPanels;
import codechicken.nei.KeyManager;
import codechicken.nei.NEIClientConfig;
import codechicken.nei.NEIClientUtils;
import codechicken.nei.api.IContextMenuProvider;
import codechicken.nei.bookmark.BookmarkGrid;
import codechicken.nei.bookmark.BookmarksGridSlot;
import codechicken.nei.guihook.GuiContainerManager;
import codechicken.nei.guihook.IContainerDrawHandler;
import codechicken.nei.guihook.IContainerInputHandler;
import codechicken.nei.guihook.IContainerObjectHandler;
import codechicken.nei.guihook.IContainerTooltipHandler;
import codechicken.nei.recipe.HoveredRecipe;
import codechicken.nei.util.NEIKeyboardUtils;

public final class ContextMenuManager
        implements IContainerInputHandler, IContainerDrawHandler, IContainerObjectHandler, IContainerTooltipHandler {

    static final Set<String> errors = new HashSet<>();

    private static final List<IContextMenuProvider> providers = new ArrayList<>();
    private static final ContextMenuManager instance = new ContextMenuManager();

    private ContextMenu menu = null;
    private GuiContainer owner = null;

    private ContextMenuManager() {}

    public static void load() {
        providers.add(0, new DefaultContextMenuProvider());
        // first in line, so an open menu sees clicks and keys before anything else
        GuiContainerManager.inputHandlers.addFirst(instance);
        GuiContainerManager.objectHandlers.addFirst(instance);
        GuiContainerManager.addDrawHandler(instance);
        GuiContainerManager.addTooltipHandler(instance);
    }

    public static synchronized void addProvider(IContextMenuProvider provider) {
        providers.add(provider);
    }

    private void close() {
        this.menu = null;
        this.owner = null;
    }

    private boolean isOpenFor(GuiContainer gui) {
        if (this.owner != gui) close();
        return this.menu != null;
    }

    private boolean open(GuiContainer gui) {
        final Point mouse = GuiDraw.getMousePosition();
        final ItemStack stack = GuiContainerManager.getStackMouseOver(gui);
        final boolean panels = NEIClientConfig.isEnabled() && !NEIClientConfig.isHidden();
        final BookmarksGridSlot slot = panels ? ItemPanels.bookmarkPanel.getSlotMouseOver(mouse.x, mouse.y) : null;
        final int groupId = slot != null ? slot.getGroupId()
                : stack == null && panels ? ItemPanels.bookmarkPanel.getHoveredGroupId(true) : -1;

        final ItemStack copy = stack != null ? stack.copy() : null;
        final HoveredRecipe recipe = copy != null ? HoveredRecipe.of(gui, copy) : null;
        final ContextMenuContext context = new ContextMenuContext(gui, mouse, copy, slot, groupId, recipe);
        final ContextMenu menu = new ContextMenu();

        synchronized (ContextMenuManager.class) {
            for (IContextMenuProvider provider : providers) {
                try {
                    provider.addEntries(context, menu);
                } catch (Exception e) {
                    NEIClientUtils.reportErrorBuffered(e, errors, provider.getClass().getName());
                }
            }
        }

        if (menu.isEmpty()) return false;

        menu.layout(mouse.x + 4, mouse.y, mouse.x - 4);
        this.menu = menu;
        this.owner = gui;
        return true;
    }

    @Override
    public boolean onHotkeyPressed(GuiContainer gui) {
        if (isOpenFor(gui)) {
            close();
            return true;
        }
        return KeyManager.isHashDown("gui.context_menu", NEIKeyboardUtils.ALT_HASH) && NEIClientConfig.isLoaded()
                && open(gui);
    }

    @Override
    public boolean keyTyped(GuiContainer gui, char keyChar, int keyCode) {
        if (!isOpenFor(gui)) return false;
        // a held key repeats, and a held modifier is part of the key or click that opened the menu
        if (!Keyboard.isRepeatEvent() && !NEIKeyboardUtils.isHashKey(keyCode)) close();
        return true;
    }

    @Override
    public boolean mouseClicked(GuiContainer gui, int mousex, int mousey, int button) {
        if (!isOpenFor(gui)) return false;

        final ContextMenu target = this.menu.menuAt(mousex, mousey);
        final int row = target != null && button == 0 ? target.rowAt(mousex, mousey) : -1;

        if (target == null || button != 0) {
            close();
        } else if (row >= 0 && target.entries.get(row).submenu == null) {
            final ContextMenuEntry entry = target.entries.get(row);
            close();

            if (entry.action != null) {
                NEIClientUtils.playClickSound();

                try {
                    entry.action.run();
                } catch (Exception e) {
                    NEIClientUtils.reportErrorBuffered(e, errors, entry.label);
                }
            }
        }

        return true;
    }

    @Override
    public boolean mouseScrolled(GuiContainer gui, int mousex, int mousey, int scrolled) {
        return isOpenFor(gui);
    }

    @Override
    public void postRenderObjects(GuiContainer gui, int mousex, int mousey) {
        if (!isOpenFor(gui)) return;

        this.menu.updateHover(mousex, mousey);
        final ContextMenu active = this.menu.hoveredMenu();
        final ContextMenuEntry hovered = active != null ? active.entries.get(active.hovered) : null;

        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT);
        GL11.glTranslatef(0, 0, 300);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glColor4f(1, 1, 1, 1);

        try {
            if (hovered != null && hovered.highlight != null) drawHighlights(hovered.highlight.get());
            this.menu.draw();

            if (hovered != null && hovered.tooltip != null && hovered.submenu == null) {
                final List<String> tooltip = new ArrayList<>(hovered.tooltip.get());
                final int y = active.rowY(active.hovered) + 8;
                if (!tooltip.isEmpty()) {
                    GuiContainerManager.drawPagedTooltip(GuiDraw.fontRenderer, active.x + active.w + 4, y, tooltip);
                }
            }
        } catch (Exception e) {
            NEIClientUtils.reportErrorBuffered(e, errors, hovered != null ? hovered.label : "context menu");
        }

        GL11.glTranslatef(0, 0, -300);
        GL11.glPopAttrib();
    }

    private static void drawHighlights(Collection<ItemStack> stacks) {
        if (!NEIClientConfig.isEnabled() || NEIClientConfig.isHidden() || NEIClientConfig.isBookmarkPanelHidden()) {
            return;
        }

        final BookmarkGrid grid = ItemPanels.bookmarkPanel.getGrid();

        for (BookmarksGridSlot slot : grid.getMask()) {
            if (slot.item != null && stacks.stream()
                    .anyMatch(stack -> NEIClientUtils.areStacksSameTypeCraftingWithNBT(stack, slot.item))) {
                final Rectangle4i rect = grid.getSlotRect(slot.slotIndex);
                GuiDraw.drawRect(rect.x, rect.y, rect.w, rect.h, 0x80FF2020);
            }
        }
    }

    @Override
    public void load(GuiContainer gui) {
        close();
    }

    @Override
    public boolean objectUnderMouse(GuiContainer gui, int mousex, int mousey) {
        return isOpenFor(gui) && this.menu.menuAt(mousex, mousey) != null;
    }

    @Override
    public boolean shouldShowTooltip(GuiContainer gui) {
        return !isOpenFor(gui);
    }

    @Override
    public List<String> handleTooltip(GuiContainer gui, int mousex, int mousey, List<String> currenttip) {
        if (isOpenFor(gui)) currenttip.clear();
        return currenttip;
    }

    @Override
    public void onKeyTyped(GuiContainer gui, char keyChar, int keyID) {}

    @Override
    public boolean lastKeyTyped(GuiContainer gui, char keyChar, int keyID) {
        return false;
    }

    @Override
    public void onMouseClicked(GuiContainer gui, int mousex, int mousey, int button) {}

    @Override
    public void onMouseUp(GuiContainer gui, int mousex, int mousey, int button) {}

    @Override
    public void onMouseScrolled(GuiContainer gui, int mousex, int mousey, int scrolled) {}

    @Override
    public void onMouseDragged(GuiContainer gui, int mousex, int mousey, int button, long heldTime) {}

    @Override
    public void onPreDraw(GuiContainer gui) {}

    @Override
    public void renderObjects(GuiContainer gui, int mousex, int mousey) {}

    @Override
    public void renderSlotUnderlay(GuiContainer gui, Slot slot) {}

    @Override
    public void renderSlotOverlay(GuiContainer gui, Slot slot) {}

    @Override
    public void guiTick(GuiContainer gui) {}

    @Override
    public void refresh(GuiContainer gui) {}

    @Override
    public ItemStack getStackUnderMouse(GuiContainer gui, int mousex, int mousey) {
        return null;
    }
}
