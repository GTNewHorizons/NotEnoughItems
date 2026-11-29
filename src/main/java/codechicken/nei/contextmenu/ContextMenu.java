package codechicken.nei.contextmenu;

import java.util.ArrayList;
import java.util.List;

import codechicken.lib.gui.GuiDraw;
import codechicken.nei.NEIClientUtils;

public class ContextMenu {

    private static final int ROW_HEIGHT = 12;
    private static final int SEPARATOR_HEIGHT = 5;
    private static final int PADDING_X = 6;
    private static final int PADDING_Y = 3;
    private static final int HINT_GAP = 14;
    private static final int ARROW_WIDTH = 10;
    private static final int MIN_WIDTH = 60;

    private static final int COLOR_BACKGROUND = 0xF0100010;
    private static final int COLOR_BORDER_TOP = 0x505000FF;
    private static final int COLOR_BORDER_BOTTOM = 0x5028007F;
    private static final int COLOR_HOVER = 0x40FFFFFF;
    private static final int COLOR_SEPARATOR = 0x30FFFFFF;
    private static final int COLOR_TEXT = 0xFFE0E0E0;
    private static final int COLOR_TEXT_HOVER = 0xFFFFFFA0;
    private static final int COLOR_HINT = 0xFF808080;

    final List<ContextMenuEntry> entries = new ArrayList<>();
    int x, y, w, h;
    int hovered = -1;
    ContextMenu child = null;
    private int[] rowOffsets = new int[0];

    public ContextMenu add(ContextMenuEntry entry) {
        this.entries.add(entry);
        return this;
    }

    /** Adds a separator. Separators at the start, at the end or next to each other are dropped. */
    public ContextMenu addSeparator() {
        return add(ContextMenuEntry.separator());
    }

    public List<ContextMenuEntry> getEntries() {
        return this.entries;
    }

    public boolean isEmpty() {
        return this.entries.stream().allMatch(ContextMenuEntry::isSeparator);
    }

    void layout(int anchorX, int anchorY, int leftEdge) {
        final List<ContextMenuEntry> rows = new ArrayList<>();

        for (ContextMenuEntry entry : this.entries) {
            if (!entry.isSeparator() || !rows.isEmpty() && !rows.get(rows.size() - 1).isSeparator()) {
                rows.add(entry);
            }
        }

        if (!rows.isEmpty() && rows.get(rows.size() - 1).isSeparator()) rows.remove(rows.size() - 1);
        this.entries.clear();
        this.entries.addAll(rows);

        this.w = MIN_WIDTH;
        this.h = PADDING_Y * 2;

        this.rowOffsets = new int[this.entries.size()];

        for (int i = 0; i < this.rowOffsets.length; i++) {
            final ContextMenuEntry entry = this.entries.get(i);
            this.rowOffsets[i] = this.h - PADDING_Y;
            this.h += height(entry);
            if (entry.isSeparator()) continue;

            final int hint = entry.hint != null ? HINT_GAP + GuiDraw.getStringWidth(entry.hint) : 0;
            final int arrow = entry.submenu != null ? ARROW_WIDTH : 0;
            this.w = Math.max(this.w, GuiDraw.getStringWidth(entry.label) + hint + arrow + PADDING_X * 2);
        }

        this.x = anchorX + this.w <= GuiDraw.displaySize().width ? anchorX : Math.max(0, leftEdge - this.w);
        this.y = Math.max(0, Math.min(anchorY, GuiDraw.displaySize().height - this.h));
    }

    private static int height(ContextMenuEntry entry) {
        return entry.isSeparator() ? SEPARATOR_HEIGHT : ROW_HEIGHT;
    }

    int rowY(int index) {
        return this.y + this.rowOffsets[index];
    }

    boolean contains(int mx, int my) {
        return mx >= this.x && mx < this.x + this.w && my >= this.y && my < this.y + this.h;
    }

    ContextMenu menuAt(int mx, int my) {
        final ContextMenu inner = this.child != null ? this.child.menuAt(mx, my) : null;
        return inner != null ? inner : contains(mx, my) ? this : null;
    }

    int rowAt(int mx, int my) {
        for (int i = 0; i < this.entries.size(); i++) {
            final int rowY = rowY(i);

            if (contains(mx, my) && my >= rowY && my < rowY + height(this.entries.get(i))) {
                return this.entries.get(i).isSeparator() ? -1 : i;
            }
        }
        return -1;
    }

    ContextMenu hoveredMenu() {
        final ContextMenu inner = this.child != null ? this.child.hoveredMenu() : null;
        return inner != null ? inner : this.hovered >= 0 ? this : null;
    }

    void updateHover(int mx, int my) {
        if (this.child != null && this.child.menuAt(mx, my) != null) {
            this.child.updateHover(mx, my);
            return;
        }

        final int row = rowAt(mx, my);
        if (!contains(mx, my) || row == this.hovered) return;

        this.hovered = row;
        this.child = null;

        if (row >= 0 && this.entries.get(row).submenu != null) {
            final ContextMenu submenu = new ContextMenu();

            try {
                this.entries.get(row).submenu.get().forEach(submenu::add);
            } catch (Exception e) {
                NEIClientUtils.reportErrorBuffered(e, ContextMenuManager.errors, this.entries.get(row).label);
            }

            if (submenu.isEmpty())
                submenu.add(ContextMenuEntry.action(NEIClientUtils.translate("context.empty"), null));
            submenu.layout(this.x + this.w - 2, rowY(row) - PADDING_Y, this.x + 2);
            this.child = submenu;
        }
    }

    void draw() {
        GuiDraw.drawRect(this.x + 1, this.y, this.w - 2, this.h, COLOR_BACKGROUND);
        GuiDraw.drawRect(this.x, this.y + 1, 1, this.h - 2, COLOR_BACKGROUND);
        GuiDraw.drawRect(this.x + this.w - 1, this.y + 1, 1, this.h - 2, COLOR_BACKGROUND);
        GuiDraw.drawGradientRect(this.x + 1, this.y + 1, 1, this.h - 2, COLOR_BORDER_TOP, COLOR_BORDER_BOTTOM);
        GuiDraw.drawGradientRect(this.x + this.w - 2, this.y + 1, 1, this.h - 2, COLOR_BORDER_TOP, COLOR_BORDER_BOTTOM);
        GuiDraw.drawRect(this.x + 1, this.y + 1, this.w - 2, 1, COLOR_BORDER_TOP);
        GuiDraw.drawRect(this.x + 1, this.y + this.h - 2, this.w - 2, 1, COLOR_BORDER_BOTTOM);

        for (int i = 0; i < this.entries.size(); i++) {
            final ContextMenuEntry entry = this.entries.get(i);
            final int rowY = rowY(i);

            if (entry.isSeparator()) {
                GuiDraw.drawRect(this.x + 4, rowY + 2, this.w - 8, 1, COLOR_SEPARATOR);
                continue;
            }

            if (i == this.hovered) GuiDraw.drawRect(this.x + 2, rowY, this.w - 4, ROW_HEIGHT, COLOR_HOVER);

            final int right = this.x + this.w - PADDING_X;
            GuiDraw.drawString(
                    entry.label,
                    this.x + PADDING_X,
                    rowY + 2,
                    i == this.hovered ? COLOR_TEXT_HOVER : COLOR_TEXT);
            if (entry.submenu != null) GuiDraw.drawStringR(">", right, rowY + 2, COLOR_HINT, true);
            if (entry.hint != null) {
                GuiDraw.drawStringR(
                        entry.hint,
                        right - (entry.submenu != null ? ARROW_WIDTH : 0),
                        rowY + 2,
                        COLOR_HINT,
                        true);
            }
        }

        if (this.child != null) this.child.draw();
    }
}
