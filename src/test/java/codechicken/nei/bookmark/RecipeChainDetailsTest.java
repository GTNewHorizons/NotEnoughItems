package codechicken.nei.bookmark;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import codechicken.nei.recipe.Recipe.RecipeId;

public class RecipeChainDetailsTest {

    @Test
    void ordersRecipesDepthFirstUnderTheRecipeTheyFeed() {
        final RecipeId machine = mock(RecipeId.class);
        final RecipeId plate = mock(RecipeId.class);
        final RecipeId ingot = mock(RecipeId.class);
        final RecipeId loopA = mock(RecipeId.class);
        final RecipeId loopB = mock(RecipeId.class);
        final Map<RecipeId, Set<RecipeId>> feeding = new HashMap<>();
        feeding.put(machine, Collections.singleton(plate));
        feeding.put(plate, Collections.singleton(ingot));
        feeding.put(loopA, Collections.singleton(loopB));
        feeding.put(loopB, Collections.singleton(loopA));

        final RecipeChainDetails details = new RecipeChainDetails();
        details.orderRecipes(new LinkedHashSet<>(Arrays.asList(ingot, loopA, plate, loopB, machine)), feeding);

        assertEquals(Arrays.asList(machine, plate, ingot, loopA, loopB), details.recipeOrder);
        assertEquals(
                Arrays.asList(0, 1, 2, 0, 1),
                Arrays.asList(
                        details.recipeDepth.get(machine),
                        details.recipeDepth.get(plate),
                        details.recipeDepth.get(ingot),
                        details.recipeDepth.get(loopA),
                        details.recipeDepth.get(loopB)));
    }
}
