package codechicken.nei;

import java.util.HashMap;
import java.util.LinkedList;
import java.util.Map;
import java.util.StringJoiner;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import codechicken.nei.util.NEIKeyboardUtils;
import codechicken.nei.util.NEIMouseUtils;
import cpw.mods.fml.client.registry.ClientRegistry;

/**
 * Registers NEI key bindings as vanilla {@link KeyBinding}s and exposes their state to the rest of NEI.
 */
public class KeyManager {

    public static interface IKeyStateTracker {

        public void tickKeyStates();
    }

    public static LinkedList<IKeyStateTracker> trackers = new LinkedList<>();
    private static final Map<String, KeyBinding> keyBindings = new HashMap<>();
    private static final Map<String, String> keyAliases = new HashMap<>();
    private static volatile boolean pendingOptionsReload = false;

    private static final int NO_INPUT_EVENT = Integer.MIN_VALUE;
    private static int currentEvent = NO_INPUT_EVENT;

    static {
        // Aliases for legacy keybinds
        keyAliases.put("gui.recipe", "recipe.recipe");
        keyAliases.put("gui.usage", "recipe.usage");
        keyAliases.put("gui.hide_bookmarks", "bookmark.hide");
    }

    public static KeyBinding registerKeyBinding(String ident, int defaultKey) {
        return keyBindings.computeIfAbsent(ident, id -> {
            final KeyBinding binding = new KeyBinding(
                    "nei.options.keys." + id,
                    NEIKeyboardUtils.unhash(defaultKey),
                    categoryFor(id));
            ClientRegistry.registerKeyBinding(binding);
            return binding;
        });
    }

    public static KeyBinding getKeyBinding(String ident) {
        return keyBindings.get(keyAliases.getOrDefault(ident, ident));
    }

    public static boolean isRegistered(String description) {
        for (KeyBinding binding : keyBindings.values()) {
            if (binding.getKeyDescription().equals(description)) {
                return true;
            }
        }
        return false;
    }

    public static int getKeyCode(String ident) {
        final KeyBinding binding = getKeyBinding(ident);
        return binding == null ? Keyboard.KEY_NONE : binding.getKeyCode();
    }

    public static boolean isKeyDown(String ident) {
        final KeyBinding binding = getKeyBinding(ident);
        if (binding == null) {
            return false;
        }

        final int keyCode = binding.getKeyCode();
        if (keyCode == Keyboard.KEY_NONE) {
            return false;
        }

        return isRawKeyDown(keyCode) && isModifierActive(binding);
    }

    private static boolean isRawKeyDown(int keyCode) {

        if (currentEvent != NO_INPUT_EVENT) {
            return keyCode == currentEvent;
        }

        if (keyCode < 0) {
            final int button = keyCode + 100;
            return Mouse.isButtonDown(button);
        }

        if (keyCode > Keyboard.KEY_NONE && keyCode < Keyboard.KEYBOARD_SIZE) {
            return Keyboard.isKeyDown(keyCode);
        }

        return false;
    }

    /**
     * Whether any NEI key binding is assigned to the given mouse button.
     */
    public static boolean isMouseBound(int button) {
        for (KeyBinding binding : keyBindings.values()) {
            if (binding.getKeyCode() == button - 100) {
                return true;
            }
        }
        return false;
    }

    private static <T> T withEvent(int code, Supplier<T> handler) {
        final int previous = currentEvent;
        currentEvent = code;
        try {
            return handler.get();
        } finally {
            currentEvent = previous;
        }
    }

    public static void handleKeyEvent(int keyCode, Runnable handler) {
        withEvent(keyCode, () -> {
            handler.run();
            return null;
        });
    }

    /**
     * Runs a hotkey handler for a click of the given mouse button if the button is bound to any NEI key binding. The
     * button is reported as down by {@link #isKeyDown} for the duration of the call, because the LWJGL button state can
     * already be released when a quick click is processed.
     *
     * @return true if the click was consumed by the handler
     */
    public static boolean handleMouseHotkey(int button, BooleanSupplier handler) {
        if (!isMouseBound(button)) {
            return false;
        }

        return withEvent(button - 100, handler::getAsBoolean);
    }

    public static boolean isHashDown(String ident) {
        return isHashDown(ident, 0);
    }

    public static boolean isHashDown(String ident, int modifierMask) {

        if (!isKeyDown(ident)) {
            return false;
        }

        if (NEIKeyboardUtils.isHashKey(getKeyCode(ident))) {
            return true;
        }

        modifierMask |= getModifierHash(getKeyBinding(ident));

        return ((modifierMask & NEIKeyboardUtils.CTRL_HASH) != 0) == NEIClientUtils.controlKey()
                && ((modifierMask & NEIKeyboardUtils.SHIFT_HASH) != 0) == NEIClientUtils.shiftKey()
                && ((modifierMask & NEIKeyboardUtils.ALT_HASH) != 0) == NEIClientUtils.altKey();
    }

    public static String getKeyName(String ident) {
        return getKeyName(ident, 0);
    }

    public static String getKeyName(String ident, int meta) {
        final int keyCode = getKeyCode(ident);
        return keyCode == Keyboard.KEY_NONE ? null
                : NEIKeyboardUtils.getKeyName(keyCode, meta | getModifierHash(getKeyBinding(ident)));
    }

    public static String getKeyName(String ident, int meta, int mouseBind) {
        final int keyCode = getKeyCode(ident);
        return keyCode == Keyboard.KEY_NONE && mouseBind == NEIMouseUtils.MOUSE_BTN_NONE ? null
                : getKeyName(keyCode, meta | getModifierHash(getKeyBinding(ident)), mouseBind);
    }

    public static String getKeyName(int keyBind, int mouseBind) {
        final int keyCode = NEIKeyboardUtils.unhash(keyBind);
        return getKeyName(keyCode, keyBind - keyCode, mouseBind);
    }

    private static String getKeyName(int keyCode, int hash, int mouseBind) {
        StringJoiner keyText = new StringJoiner(" + ");
        String keyHash = keyCode == Keyboard.KEY_NONE && hash == 0 ? "" : NEIKeyboardUtils.getKeyName(keyCode, hash);
        String mouseHash = mouseBind == NEIMouseUtils.MOUSE_BTN_NONE ? "" : NEIMouseUtils.getKeyName(mouseBind);

        if (!keyHash.isEmpty()) {
            keyText.add(keyHash);
        }

        if (!mouseHash.isEmpty()) {
            keyText.add(mouseHash);
        }

        return keyText.toString();
    }

    private static int getModifierHash(KeyBinding binding) {
        return binding != null && NEIModContainer.isControllingLoaded() ? ControllingCompat.getModifierHash(binding)
                : 0;
    }

    /**
     * Controlling's rule for key presses: a binding with a modifier needs it held, and a binding without one gives way
     * to another binding on the same key whose modifier is held.
     */
    private static boolean isModifierActive(KeyBinding binding) {
        if (!NEIModContainer.isControllingLoaded()) return true;

        final int held = (NEIClientUtils.controlKey() ? NEIKeyboardUtils.CTRL_HASH : 0)
                | (NEIClientUtils.shiftKey() ? NEIKeyboardUtils.SHIFT_HASH : 0)
                | (NEIClientUtils.altKey() ? NEIKeyboardUtils.ALT_HASH : 0);
        final int required = getModifierHash(binding);

        if (required != 0) return (held & required) == required;

        for (KeyBinding other : Minecraft.getMinecraft().gameSettings.keyBindings) {
            final int modifier = other.getKeyCode() == binding.getKeyCode() ? getModifierHash(other) : 0;
            if (modifier != 0 && (held & modifier) == modifier) return false;
        }

        return true;
    }

    public static boolean isPressed(String ident) {
        final KeyBinding binding = getKeyBinding(ident);
        return binding != null && binding.isPressed();
    }

    private static String categoryFor(String ident) {
        final int dot = ident.indexOf('.');
        return dot < 0 ? "nei.options.keys" : "nei.options.keys." + ident.substring(0, dot);
    }

    public static void requestOptionsReload() {
        pendingOptionsReload = true;
    }

    public static void tickKeyStates() {

        if (pendingOptionsReload) {
            pendingOptionsReload = false;
            Minecraft.getMinecraft().gameSettings.loadOptions();
        }

        for (IKeyStateTracker tracker : trackers) tracker.tickKeyStates();
    }
}
