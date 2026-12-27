package codechicken.nei.theme;

import net.minecraft.util.ResourceLocation;

import codechicken.nei.drawable.Drawable;
import codechicken.nei.drawable.DrawableResource;

public final class UIBookmarkTexture {

    public static final Drawable ARROW_H = UISprite.of("bookmark/arrow_h", 16, 5);
    public static final Drawable ARROW_V = UISprite.of("bookmark/arrow_v", 5, 16);

    public static final DrawableResource GROUP = group(0);
    public static final DrawableResource GROUP_CHAIN = group(1);

    private UIBookmarkTexture() {}

    private static DrawableResource group(int frame) {
        final ResourceLocation texture = new ResourceLocation("nei", "textures/gui/bookmark/group.png");
        return new DrawableResource(texture, 0, frame * 34, 7, 34, 0, 0, 0, 0, 7, 68);
    }

}
