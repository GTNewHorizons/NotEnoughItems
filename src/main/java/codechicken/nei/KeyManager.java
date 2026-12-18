package codechicken.nei;

import java.util.HashMap;
import java.util.LinkedList;
import java.util.Map;
import java.util.StringJoiner;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import com.blamejared.controlling.api.ComboModifier;
import com.blamejared.controlling.api.ControllingApi;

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
    private static final Map<String, KeyBinding> keyBindings = new ConcurrentHashMap<>();
    private static final Map<String, String> keyAliases = new HashMap<>();
    private static final Map<KeyBinding, Integer> keyModifiers = new ConcurrentHashMap<>();
    private static volatile boolean pendingOptionsReload = false;

    private static final int NO_INPUT_EVENT = Integer.MIN_VALUE;
    private static int currentEvent = NO_INPUT_EVENT;

    static {
        // Aliases for legacy keybinds
        keyAliases.put("gui.recipe", "recipe.recipe");
        keyAliases.put("gui.usage", "recipe.usage");
        keyAliases.put("gui.hide_bookmarks", "bookmark.hide");
        keyAliases.put("itemzoom.toggle", "itemzoom.switch");
    }

    public static KeyBinding registerKeyBinding(String ident, int defaultKey) {
        return keyBindings.computeIfAbsent(ident, id -> {
            final int keyCode = NEIKeyboardUtils.unhash(defaultKey);
            final boolean combo = defaultKey != keyCode && NEIModContainer.isControllingLoaded();
            final String description = "nei.options.keys." + id + (combo ? ".combo" : "");
            final KeyBinding binding = new KeyBinding(description, keyCode, categoryFor(id));
            ClientRegistry.registerKeyBinding(binding);

            if (combo) {
                ControllingApi.setDefaultComboKeyBinding(binding, comboModifier(defaultKey));
            } else if (defaultKey != keyCode) {
                keyModifiers.put(binding, defaultKey - keyCode);
            }

            return binding;
        });
    }

    private static ComboModifier comboModifier(int hash) {
        if ((hash & NEIKeyboardUtils.CTRL_HASH) != 0) {
            return ComboModifier.CONTROL;
        }

        return (hash & NEIKeyboardUtils.SHIFT_HASH) != 0 ? ComboModifier.SHIFT : ComboModifier.ALT;
    }

    private static int modifierMask(KeyBinding binding) {
        if (!NEIModContainer.isControllingLoaded()) {
            return keyModifiers.getOrDefault(binding, 0);
        }

        return switch (ControllingApi.getComboModifier(binding)) {
            case CONTROL -> NEIKeyboardUtils.CTRL_HASH;
            case SHIFT -> NEIKeyboardUtils.SHIFT_HASH;
            case ALT -> NEIKeyboardUtils.ALT_HASH;
            default -> 0;
        };
    }

    public static KeyBinding registerBaseKeyBinding(String ident, int defaultKey) {
        if (NEIKeyboardUtils.unhash(defaultKey) != defaultKey) {
            throw new IllegalArgumentException("Base key binding " + ident + " cannot have a default modifier");
        }

        final KeyBinding binding = registerKeyBinding(ident, defaultKey);
        if (NEIModContainer.isControllingLoaded()) {
            ControllingApi.setModifiersDisabled(binding, true);
        }
        return binding;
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

        final int modifierMask = modifierMask(binding);
        final int modifiersDown = modifiersDown();
        if ((modifiersDown & modifierMask) != modifierMask) {
            return false;
        }

        if (modifierMask == 0 && NEIModContainer.isControllingLoaded() && isShadowedByCombo(binding, modifiersDown)) {
            return false;
        }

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

    private static boolean isShadowedByCombo(KeyBinding binding, int modifiersDown) {
        if (ControllingApi.areModifiersDisabled(binding) || NEIKeyboardUtils.isHashKey(binding.getKeyCode())) {
            return false;
        }

        for (KeyBinding other : keyBindings.values()) {
            if (other != binding && other.getKeyCode() == binding.getKeyCode()) {
                final int otherMask = modifierMask(other);
                if (otherMask != 0 && (modifiersDown & otherMask) == otherMask) {
                    return true;
                }
            }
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

        return modifiersDown() == (modifierMask | modifierMask(getKeyBinding(ident)));
    }

    private static int modifiersDown() {
        return (NEIClientUtils.controlKey() ? NEIKeyboardUtils.CTRL_HASH : 0)
                | (NEIClientUtils.shiftKey() ? NEIKeyboardUtils.SHIFT_HASH : 0)
                | (NEIClientUtils.altKey() ? NEIKeyboardUtils.ALT_HASH : 0);
    }

    public static String getKeyName(String ident) {
        return getKeyName(ident, 0);
    }

    public static String getKeyName(String ident, int meta) {
        final int keyCode = getKeyCode(ident);

        if (keyCode == Keyboard.KEY_NONE) {
            return null;
        }

        return NEIKeyboardUtils.getKeyName(keyCode, meta | modifierMask(getKeyBinding(ident)));
    }

    public static String getKeyName(String ident, int meta, int mouseBind) {
        final int keyCode = getKeyCode(ident);
        return keyCode == Keyboard.KEY_NONE && mouseBind == NEIMouseUtils.MOUSE_BTN_NONE ? null
                : getKeyName(keyCode, meta, mouseBind);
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
