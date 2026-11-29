package codechicken.nei.contextmenu;

import java.util.List;
import java.util.function.Supplier;

public class ContextMenuEntry {

    final String label;
    final Runnable action;
    final Supplier<List<ContextMenuEntry>> submenu;
    String hint;

    private ContextMenuEntry(String label, Runnable action, Supplier<List<ContextMenuEntry>> submenu) {
        this.label = label;
        this.action = action;
        this.submenu = submenu;
    }

    public static ContextMenuEntry action(String label, Runnable action) {
        return new ContextMenuEntry(label, action, null);
    }

    public static ContextMenuEntry submenu(String label, Supplier<List<ContextMenuEntry>> entries) {
        return new ContextMenuEntry(label, null, entries);
    }

    public static ContextMenuEntry separator() {
        return new ContextMenuEntry(null, null, null);
    }

    public ContextMenuEntry hint(String hint) {
        this.hint = hint;
        return this;
    }

    boolean isSeparator() {
        return this.label == null;
    }
}
