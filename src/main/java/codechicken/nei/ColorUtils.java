package codechicken.nei;

import java.util.function.IntSupplier;

import com.gtnewhorizon.gtnhlib.color.ColorResource;

public class ColorUtils {

    public static final ThemeColor
    // spotless:off
        textGray            = rgb("textGray",             "0x404040"),
        textLightGray       = rgb("textLightGray",        "0x606060"),
        recipeTitle         = rgb("recipeTitle",          "0xFFFFFF"),
        recipeTitleBG       = argb("recipeTitleBG",       "0x30000000"),
        recipeTitleHover    = rgb("recipeTitleHover",     "0xFFFF55"),
        recipeBadge         = rgb("recipeBadge",          "0xFDD835"),

        subsetWidget        = rgb("subsetWidget",         "0xAA00AA"),
        buttonLabelNormal   = rgb("buttonLabelNormal",    "0xE0E0E0"),
        buttonLabelHover    = rgb("buttonLabelHover",     "0xFFFFA0"),
        buttonLabelDisabled = rgb("buttonLabelDisabled",  "0x601010"),
        buttonLabelInactive = rgb("buttonLabelInactive",  "0xA0A0A0"),

        buttonIconNormal                 = argb("buttonIconNormal",                "0xFFFFFFFF"),
        buttonIconHover                  = argb("buttonIconHover",                 "0xFFFFFFA0"),
        buttonIconActive                 = argb("buttonIconActive",                "0xFFFFFFA0"),
        buttonIconDisabled               = argb("buttonIconDisabled",              "0xFF808080"),

        buttonIconFavoriteNormal         = argb("buttonIconFavoriteNormal",        "0xFF75C775"),
        buttonIconFavoriteHover          = argb("buttonIconFavoriteHover",         "0xFF9ED89E"),
        buttonIconFavoriteActive         = argb("buttonIconFavoriteActive",        "0xFF9ED89E"),
        buttonIconFavoriteDisabled       = argb("buttonIconFavoriteDisabled",      "0xFF3A633A"),

        buttonIconOverlayErrorNormal     = argb("buttonIconOverlayErrorNormal",    "0xFFD14545"),
        buttonIconOverlayErrorHover      = argb("buttonIconOverlayErrorHover",     "0xFFDF7D7D"),
        buttonIconOverlayErrorActive     = argb("buttonIconOverlayErrorActive",    "0xFFDF7D7D"),
        buttonIconOverlayErrorDisabled   = argb("buttonIconOverlayErrorDisabled",  "0xFF682222"),

        buttonIconOptionNormal           = argb("buttonIconOptionNormal",          "0xFFFFFFFF"),
        buttonIconOptionHover            = argb("buttonIconOptionHover",           "0xFFFFFFA0"),
        buttonIconOptionActive           = argb("buttonIconOptionActive",          "0xFF2E2E2E"),
        buttonIconOptionDisabled         = argb("buttonIconOptionDisabled",        "0xFF808080"),

        craftingTreeLine    = argb("craftingTreeLine",    "0xFF888888");
    // spotless:on

    private static ThemeColor rgb(String name, String hex) {
        return create(name, hex, false);
    }

    private static ThemeColor argb(String name, String hex) {
        return create(name, hex, true);
    }

    private static ThemeColor create(String name, String hex, boolean argb) {

        if (NEIModContainer.isGTNHLibLoaded()) {
            return new ThemeColor(new ColorResource("nei", name, hex, argb)::getColor);
        }

        final long value = Long.parseLong(hex.substring(2), 16);
        final int color = argb ? (int) value : (int) (0xFF000000L | value);
        return new ThemeColor(() -> color);
    }

    public static final class ThemeColor {

        private final IntSupplier source;

        private ThemeColor(IntSupplier source) {
            this.source = source;
        }

        public int getColor() {
            return this.source.getAsInt();
        }
    }
}
