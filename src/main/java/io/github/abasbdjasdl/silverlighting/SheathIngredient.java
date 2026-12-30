package io.github.abasbdjasdl.silverlighting;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/** Expand explicit silver-bamboo inputs once at recipe load. Never relax a tag or an unrelated predicate. */
public final class SheathIngredient {
    private static final JsonPrimitive SILVER = new JsonPrimitive("slashblade:slashblade_silverbamboo");
    private static final JsonPrimitive SHEATH = new JsonPrimitive("silverlighting:sheath");

    private SheathIngredient() {}

    public static JsonObject expand(JsonObject recipe) {
        if (!recipe.has("type") || !recipe.get("type").isJsonPrimitive()) return recipe;
        String type = recipe.get("type").getAsString();
        if (!type.startsWith("slashblade:") && !recipe.has("blade")
                && !type.equals("minecraft:crafting_shaped") && !type.equals("minecraft:crafting_shapeless")
                && !type.equals("minecraft:smithing_transform")) return recipe;

        if (recipe.has("key") && recipe.get("key").isJsonObject()) {
            recipe.getAsJsonObject("key").entrySet().forEach(e -> e.setValue(withAlternative(e.getValue())));
        }
        if (recipe.has("ingredients") && recipe.get("ingredients").isJsonArray()) {
            JsonArray inputs = recipe.getAsJsonArray("ingredients");
            for (int i = 0; i < inputs.size(); i++) inputs.set(i, withAlternative(inputs.get(i)));
        }
        if (recipe.has("base")) recipe.add("base", withAlternative(recipe.get("base")));
        if (recipe.has("addition")) recipe.add("addition", withAlternative(recipe.get("addition")));
        return recipe;
    }

    private static JsonElement withAlternative(JsonElement input) {
        if (input.isJsonArray()) {
            JsonArray choices = input.getAsJsonArray();
            int n = choices.size();
            for (int i = 0; i < n; i++) {
                JsonObject extra = alternative(choices.get(i));
                if (extra != null && !choices.contains(extra)) choices.add(extra);
            }
            return input;
        }
        JsonObject extra = alternative(input);
        if (extra == null) return input;
        JsonArray choices = new JsonArray();
        choices.add(input);
        choices.add(extra);
        return choices;
    }

    private static JsonObject alternative(JsonElement input) {
        if (!input.isJsonObject()) return null;
        JsonObject value = input.getAsJsonObject();
        boolean multi = value.has("items") && value.get("items").isJsonArray();
        if (!SILVER.equals(value.get("item")) && !(multi && value.getAsJsonArray("items").contains(SILVER))) return null;
        if (multi && value.getAsJsonArray("items").contains(SHEATH)) return null;
        if (value.has("type") && !new JsonPrimitive("slashblade:blade").equals(value.get("type"))) return null;
        if (!value.has("type") && value.size() != 1) return null;

        JsonObject replacement = value.deepCopy();
        replacement.remove("items");
        replacement.add("item", SHEATH);
        // A sheath already represents a fractured blade. Keep the complete request,
        // including kill, refine, soul, enchantments and every other sword type.
        if (replacement.has("request") && replacement.get("request").isJsonObject()) {
            JsonElement types = replacement.getAsJsonObject("request").get("sword_type");
            if (types != null && types.isJsonArray()) {
                types.getAsJsonArray().asList().removeIf(t -> "broken".equalsIgnoreCase(t.getAsString()));
            }
        }
        return replacement;
    }
}
