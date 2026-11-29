package codechicken.nei;

import net.minecraft.client.settings.KeyBinding;

import com.blamejared.controlling.api.ControllingApi;

import codechicken.nei.util.NEIKeyboardUtils;

final class ControllingCompat {

    private ControllingCompat() {}

    static int getModifierHash(KeyBinding binding) {
        return switch (ControllingApi.getComboModifier(binding)) {
            case CONTROL -> NEIKeyboardUtils.CTRL_HASH;
            case SHIFT -> NEIKeyboardUtils.SHIFT_HASH;
            case ALT -> NEIKeyboardUtils.ALT_HASH;
            default -> 0;
        };
    }
}
