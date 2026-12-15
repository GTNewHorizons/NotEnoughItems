package codechicken.nei;

import net.minecraft.client.settings.KeyBinding;

import com.blamejared.controlling.api.ControllingApi;

final class ControllingCompat {

    private static boolean apiAvailable = true;

    private ControllingCompat() {}

    static void disableModifiers(KeyBinding binding) {
        if (!apiAvailable) {
            return;
        }
        try {
            ControllingApi.setModifiersDisabled(binding, true);
        } catch (NoClassDefFoundError | NoSuchMethodError e) {
            apiAvailable = false;
        }
    }
}
