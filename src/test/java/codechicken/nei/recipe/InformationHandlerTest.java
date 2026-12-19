package codechicken.nei.recipe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mockStatic;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import codechicken.nei.NEIClientUtils;

class InformationHandlerTest {

    // Logging goes through NEIClientConfig, which can't initialize without a running client.
    private static MockedStatic<NEIClientUtils> utils;

    @BeforeAll
    static void setUp() {
        utils = mockStatic(NEIClientUtils.class);
        InformationHandler.registerToken("test.join", args -> String.join("+", args));
        InformationHandler.registerToken("test.dollar", args -> "$1\\");
        InformationHandler.registerToken("test.brace", args -> "\\{");
        InformationHandler.registerToken("test.fail", args -> { throw new IllegalStateException(); });
    }

    @AfterAll
    static void tearDown() {
        utils.close();
    }

    @Test
    @DisplayName("token with arguments is replaced")
    void replacesTokenWithArguments() {
        assertEquals("Moves 1+2 per tick", InformationHandler.expandTokens("Moves {test.join:1,2} per tick"));
    }

    @Test
    @DisplayName("token without arguments is replaced")
    void replacesTokenWithoutArguments() {
        assertEquals("[]", InformationHandler.expandTokens("[{test.join}]"));
    }

    @Test
    @DisplayName("every token in the text is replaced")
    void replacesEveryToken() {
        assertEquals("a and b", InformationHandler.expandTokens("{test.join:a} and {test.join:b}"));
    }

    @Test
    @DisplayName("replacement text is not read as a regex replacement")
    void keepsReplacementLiteral() {
        assertEquals("cost $1\\", InformationHandler.expandTokens("cost {test.dollar}"));
    }

    @Test
    @DisplayName("text without tokens is unchanged")
    void keepsPlainText() {
        assertEquals("Plain {text} here", InformationHandler.expandTokens("Plain {text} here"));
    }

    @Test
    @DisplayName("NBT argument with nested braces and commas stays whole")
    void keepsNbtArgumentWhole() {
        assertEquals(
                "{FluidName:\"water\",Amount:1000}+2",
                InformationHandler.expandTokens("{test.join:{FluidName:\"water\",Amount:1000},2}"));
    }

    @Test
    @DisplayName("JSON argument with lists and nested objects stays whole")
    void keepsJsonArgumentWhole() {
        assertEquals(
                "{\"a\":[1,2],\"b\":{\"c\":3}}",
                InformationHandler.expandTokens("{test.join:{\"a\":[1,2],\"b\":{\"c\":3}}}"));
    }

    @Test
    @DisplayName("braces and commas inside quotes don't end the argument")
    void ignoresBracesInQuotes() {
        assertEquals("\"}{,\\\"\"+x", InformationHandler.expandTokens("{test.join:\"}{,\\\"\",x}"));
    }

    @Test
    @DisplayName("unclosed token is shown as written and later tokens are still replaced")
    void keepsUnclosedToken() {
        assertEquals("{test.join:{a} 1", InformationHandler.expandTokens("{test.join:{a} {test.join:1}"));
    }

    @Test
    @DisplayName("escaped token is shown as written without the backslash")
    void keepsEscapedToken() {
        assertEquals("{test.join:1} 2", InformationHandler.expandTokens("\\{test.join:1} {test.join:2}"));
    }

    @Test
    @DisplayName("escaped brace outside a token loses the backslash")
    void unescapesPlainBrace() {
        assertEquals("Plain {text}", InformationHandler.expandTokens("Plain \\{text}"));
    }

    @Test
    @DisplayName("backslash in a token result is kept")
    void keepsBackslashInResult() {
        assertEquals("\\{", InformationHandler.expandTokens("{test.brace}"));
    }

    @Test
    @DisplayName("failing token stays as written and others are still replaced")
    void keepsFailingToken() {
        assertEquals("{test.fail:1} 2", InformationHandler.expandTokens("{test.fail:1} {test.join:2}"));
    }

    @Test
    @DisplayName("built-in token with a bad number stays as written")
    void keepsBadNumber() {
        assertEquals("{fluid:abc}", InformationHandler.expandTokens("{fluid:abc}"));
    }
}
