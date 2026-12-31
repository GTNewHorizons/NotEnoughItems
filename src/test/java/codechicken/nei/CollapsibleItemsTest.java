package codechicken.nei;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import codechicken.lib.inventory.InventoryUtils;
import codechicken.nei.api.API;
import codechicken.nei.api.ItemFilter;

class CollapsibleItemsTest {

    private static final String EXTEND = "; {\"extend\":\"gregtech:plate_dense\"}";
    private final Item item = new Item();
    private MockedStatic<InventoryUtils> inventory;

    @BeforeEach
    void setup() {
        inventory = mockStatic(InventoryUtils.class, CALLS_REAL_METHODS);
        inventory.when(() -> InventoryUtils.actualDamage(any(ItemStack.class)))
                .thenAnswer(call -> call.getArgument(0, ItemStack.class).getItemDamage());
    }

    @AfterEach
    void reset() {
        inventory.close();
        CollapsibleItems.groups.clear();
        CollapsibleItems.apiGroups.clear();
        CollapsibleItems.clearCache();
    }

    private void reload(String... lines) {
        CollapsibleItems.groups.clear();
        CollapsibleItems.clearCache();
        Map<String, List<ItemFilter>> extensions = new HashMap<>();
        CollapsibleItems.parseFile(Arrays.asList(lines), extensions);
        CollapsibleItems.addApiGroups(extensions);
    }

    private int index(int damage) {
        ItemStack stack = new ItemStack(item, 1, damage);
        CollapsibleItems.putItem(stack);
        return CollapsibleItems.getGroupIndex(stack);
    }

    @Test
    void extensionsShareOneGroupAndExpireOnReload() {
        API.addCollapsibleGroup(Collections.singletonList(new ItemStack(item))).setId("gregtech:plate_dense");
        reload(EXTEND, "1", EXTEND, "2");
        assertEquals(1, CollapsibleItems.groups.size());
        assertEquals("", CollapsibleItems.getDisplayName(0));
        assertEquals(0, index(0));
        assertEquals(0, index(1));
        assertEquals(0, index(2));
        assertTrue(CollapsibleItems.getItemFilter().matches(new ItemStack(item, 1, 2)));
        String guid = CollapsibleItems.groups.get(0).guid;
        reload();
        assertEquals(guid, CollapsibleItems.groups.get(0).guid);
        assertEquals(0, index(0));
        assertEquals(-1, index(1));
        assertEquals(-1, index(2));
    }

    @Test
    void stringFilterSupportsBothIdAndName() {
        API.addCollapsibleGroup("0").setId("gregtech:plate_dense").setName("gregtech.group.plate_dense");
        reload(EXTEND, "1");
        assertEquals(0, index(0));
        assertEquals(0, index(1));
        assertEquals("gregtech.group.plate_dense", CollapsibleItems.groups.get(0).unlocalizedName);
    }

    @Test
    void extensionCannotReviveAnEmptyFilter() {
        API.addCollapsibleGroup("").setId("gregtech:plate_dense");
        reload(EXTEND, "1");
        assertTrue(CollapsibleItems.isEmpty());
    }

    @Test
    void missingTargetDoesNotCreateAGroupOrExtendLegacyGroups() {
        API.addCollapsibleGroup(Collections.singletonList(new ItemStack(item))).setName("gregtech:plate_dense");
        API.addCollapsibleGroup("3");
        reload(EXTEND, "1", "2");
        assertEquals(-1, index(1));
        assertEquals(0, index(2));
        assertEquals(1, index(0));
        assertEquals(2, index(3));
    }

    @Test
    void invalidExtensionDoesNotConsumeTheNextGroup() {
        reload(EXTEND, "|", "1");
        assertEquals(0, index(1));
    }

    @Test
    void extensionKeepsApiPriority() {
        API.addCollapsibleGroup("2");
        API.addCollapsibleGroup(Collections.singletonList(new ItemStack(item))).setId("gregtech:plate_dense");
        reload(EXTEND, "1-3", "1");
        assertEquals(0, index(1));
        assertEquals(1, index(2));
        assertEquals(2, index(3));
    }
}
