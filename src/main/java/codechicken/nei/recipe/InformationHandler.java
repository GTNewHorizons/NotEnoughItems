package codechicken.nei.recipe;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

import codechicken.lib.gui.GuiDraw;
import codechicken.nei.ClientHandler;
import codechicken.nei.NEIClientConfig;
import codechicken.nei.NEIClientUtils;
import codechicken.nei.PositionedStack;
import codechicken.nei.api.ItemFilter;
import codechicken.nei.util.ItemStackFilterParser;

public class InformationHandler extends TemplateRecipeHandler {

    private static final List<InformationPage> ITEM_INFO = new ArrayList<>();
    private static final Map<String, Function<String[], String>> TOKENS = new ConcurrentHashMap<>();

    static {
        registerToken("fluid", args -> NEIClientUtils.formatFluid(parseNumber(args[0])));
        registerToken("number", args -> NEIClientUtils.formatNumber(parseNumber(args[0])));
    }

    public static void addInformationPage(String filter, String description) {
        if (filter.isEmpty() || description.isEmpty()) return;
        ITEM_INFO.add(new InformationPage(filter, description));
    }

    public static void registerToken(String name, Function<String[], String> formatter) {
        TOKENS.put(name, formatter);
    }

    static String expandTokens(String text) {
        final StringBuilder result = new StringBuilder(text.length());
        final List<String> parts = new ArrayList<>();
        int i = 0;

        while (i < text.length()) {
            final char c = text.charAt(i);

            if (c == '\\' && i + 1 < text.length() && text.charAt(i + 1) == '{') {
                result.append('{');
                i += 2;
                continue;
            }

            if (c == '{') {
                parts.clear();
                final int end = parseToken(text, i, parts);

                if (end > 0) {
                    result.append(expandToken(text.substring(i, end), parts));
                    i = end;
                    continue;
                }
            }

            result.append(c);
            i++;
        }

        return result.toString();
    }

    private static int parseToken(String text, int start, List<String> parts) {
        int i = start + 1;
        while (i < text.length() && isNameChar(text.charAt(i))) i++;
        if (i == start + 1 || i == text.length()) return -1;

        parts.add(text.substring(start + 1, i));
        if (text.charAt(i) == '}') return i + 1;
        if (text.charAt(i) != ':') return -1;

        int argStart = ++i;
        int depth = 0;
        boolean quoted = false;

        for (; i < text.length(); i++) {
            final char c = text.charAt(i);

            if (quoted) {
                if (c == '\\') i++;
                else if (c == '"') quoted = false;
            } else if (c == '"') {
                quoted = true;
            } else if (c == '{' || c == '[') {
                depth++;
            } else if ((c == '}' || c == ']') && depth > 0) {
                depth--;
            } else if (c == '}') {
                parts.add(text.substring(argStart, i));
                return i + 1;
            } else if (c == ',' && depth == 0) {
                parts.add(text.substring(argStart, i));
                argStart = i + 1;
            }
        }

        return -1;
    }

    private static boolean isNameChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '.';
    }

    private static String expandToken(String token, List<String> parts) {
        final Function<String[], String> formatter = TOKENS.get(parts.get(0));

        if (formatter == null) {
            NEIClientUtils.warnOnce("infoToken:" + token, "[NEI Info] Unknown token " + token);
            return token;
        }

        try {
            return Objects.requireNonNull(formatter.apply(parts.subList(1, parts.size()).toArray(new String[0])));
        } catch (Throwable t) {
            NEIClientUtils.errorOnce("infoToken:" + token, "[NEI Info] Failed to expand token " + token, t);
            return token;
        }
    }

    private static Number parseNumber(String text) {
        text = text.trim();
        if (text.indexOf('.') >= 0) return Double.parseDouble(text);
        return Long.parseLong(text);
    }

    public static void populateStacks(ItemStack stack) {
        for (InformationPage page : ITEM_INFO) {
            page.addItem(stack);
        }
    }

    @Override
    public void drawExtras(int recipe) {
        final CachedInfoPage page = (CachedInfoPage) this.arecipes.get(recipe);
        drawWrappedText(page.getLines(), 4, 24);
    }

    private void drawWrappedText(List<String> lines, int x, int y) {
        final FontRenderer font = Minecraft.getMinecraft().fontRenderer;
        for (String line : lines) {
            font.drawString(line, x, y, 0);
            y += 10;
        }
    }

    public static void clearCache() {
        for (InformationPage page : ITEM_INFO) {
            page.items.clear();
        }
    }

    @Override
    public String getRecipeName() {
        return NEIClientUtils.translate("recipe.information");
    }

    @Override
    public String getOverlayIdentifier() {
        return "information";
    }

    @Override
    public void loadCraftingRecipes(ItemStack result) {
        for (InformationPage page : ITEM_INFO) {
            if (page.filter.matches(result)) {
                arecipes.add(new CachedInfoPage(page));
            }
        }
    }

    @Override
    public void loadUsageRecipes(ItemStack ingredient) {
        loadCraftingRecipes(ingredient);
    }

    @Override
    public String getGuiTexture() {
        return "nei:textures/gui/recipebg.png";
    }

    @Override
    public void drawBackground(int recipe) {
        GL11.glColor4f(1, 1, 1, 1);
        GuiDraw.changeTexture(getGuiTexture());
        GuiDraw.drawTexturedModalRect(0, 0, 7, 13, 166, 65);
    }

    @Override
    public int getRecipeHeight(int recipe) {
        final CachedInfoPage page = (CachedInfoPage) this.arecipes.get(recipe);
        return 24 + page.getLines().size() * 10;
    }

    private class CachedInfoPage extends CachedRecipe {

        private final PositionedStack stack;
        private final List<String> lines;

        public CachedInfoPage(InformationPage page) {
            final FontRenderer font = Minecraft.getMinecraft().fontRenderer;
            final String info = expandTokens(StatCollector.translateToLocal(page.info)).replace("\\n", "\n");

            this.lines = font.listFormattedStringToWidth(info, 156);
            this.stack = new PositionedStack(page.items, 75, 2);
        }

        @Override
        public PositionedStack getResult() {
            return null;
        }

        @Override
        public List<PositionedStack> getIngredients() {
            return Collections.singletonList(this.stack);
        }

        public List<String> getLines() {
            return lines;
        }
    }

    private static class InformationPage {

        final List<ItemStack> items = new ArrayList<>();
        final String info;
        final ItemFilter filter;

        public InformationPage(String filter, String info) {
            this.filter = ItemStackFilterParser.parse(filter.trim());
            this.info = info;
        }

        /**
         * Adds the item stack if it matches the filter.
         */
        public void addItem(ItemStack stack) {
            if (filter.matches(stack)) items.add(stack);
        }
    }

    public static void load() {
        ClientHandler.loadSettingsFile(
                "informationpages.cfg",
                lines -> parseFile(lines.collect(Collectors.toCollection(ArrayList::new))));
    }

    private static void parseFile(List<String> lines) {
        for (String rawLine : lines) {
            String line = rawLine.trim();

            int sepIndex = line.indexOf('=');
            if (sepIndex == -1) {
                NEIClientConfig.logger.warn("[NEI Info] Invalid line (no '=') in config: {}", line);
                continue;
            }

            String filter = line.substring(0, sepIndex).trim();
            String description = line.substring(sepIndex + 1).trim();
            addInformationPage(filter, description);
        }
    }
}
