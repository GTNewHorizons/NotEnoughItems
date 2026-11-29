package codechicken.nei.api;

import codechicken.nei.contextmenu.ContextMenu;
import codechicken.nei.contextmenu.ContextMenuContext;

/** Adds entries to NEI's context menu. Register with {@link API#addContextMenuProvider}. */
public interface IContextMenuProvider {

    /** Called each time the menu opens, after NEI's own entries. An empty menu doesn't open. */
    void addEntries(ContextMenuContext context, ContextMenu menu);
}
