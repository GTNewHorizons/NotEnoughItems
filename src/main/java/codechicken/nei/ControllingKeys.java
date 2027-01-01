package codechicken.nei;

import net.minecraft.client.settings.KeyBinding;

import com.blamejared.controlling.api.ComboModifier;
import com.blamejared.controlling.api.ControllingApi;
import com.blamejared.controlling.api.KeyConflictContext;

import codechicken.nei.util.NEIKeyboardUtils;

/**
 * Controlling API calls for {@link KeyManager}. Kept apart so verifying KeyManager does not load Controlling classes
 * (e.g. IKeyConflictContext) when Controlling is absent; call only if {@link NEIModContainer#isControllingLoaded()}.
 */
final class ControllingKeys {

    private ControllingKeys() {}

    static void setDefaultModifier(KeyBinding binding, int hash) {
        ControllingApi.setDefaultComboKeyBinding(binding, comboModifier(hash));
    }

    private static ComboModifier comboModifier(int hash) {
        if ((hash & NEIKeyboardUtils.CTRL_HASH) != 0) {
            return ComboModifier.CONTROL;
        }

        return (hash & NEIKeyboardUtils.SHIFT_HASH) != 0 ? ComboModifier.SHIFT : ComboModifier.ALT;
    }

    static int modifierMask(KeyBinding binding) {
        return switch (ControllingApi.getComboModifier(binding)) {
            case CONTROL -> NEIKeyboardUtils.CTRL_HASH;
            case SHIFT -> NEIKeyboardUtils.SHIFT_HASH;
            case ALT -> NEIKeyboardUtils.ALT_HASH;
            default -> 0;
        };
    }

    static void disableModifiers(KeyBinding binding) {
        ControllingApi.setModifiersDisabled(binding, true);
    }

    static boolean areModifiersDisabled(KeyBinding binding) {
        return ControllingApi.areModifiersDisabled(binding);
    }

    static void setGuiContext(KeyBinding binding) {
        ControllingApi.setConflictContext(binding, KeyConflictContext.GUI);
    }

    static void setGameContext(KeyBinding binding) {
        ControllingApi.setConflictContext(binding, KeyConflictContext.IN_GAME);
    }
}
