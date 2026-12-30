
package com.routemindai.ai;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

public class ModelRegistry {

    private static List<String> cachedModels = List.of();

    private static long lastUpdated = 0;

    private static final long CACHE_DURATION =
        10 * 60 * 1000;

    public static synchronized List<String>
            getAvailableModels() throws Exception {

        long now = System.currentTimeMillis();

        if (!cachedModels.isEmpty()
                && now - lastUpdated < CACHE_DURATION) {

            return cachedModels;
        }

        JsonArray models =
            OpenRouterClient.getFreeModels();

        List<String> available = new ArrayList<>();

        for (var item : models) {

            JsonObject model = item.getAsJsonObject();

            String id = model.get("id").getAsString();

            if (OpenRouterClient.freeId(id)) {
                available.add(id);
            }
        }

        cachedModels = List.copyOf(available);

        lastUpdated = now;

        return cachedModels;
    }

    public static boolean isAllowed(String model)
            throws Exception {

        return model != null
            && OpenRouterClient.freeId(model)
            && getAvailableModels().contains(model);
    }

    public static String getDefaultModel()
            throws Exception {

        List<String> models = getAvailableModels();

        if (models.contains("openrouter/free")) return "openrouter/free";
        String preferred =
            "google/gemma-4-31b-it:free";

        if (models.contains(preferred)) {
            return preferred;
        }

        if (models.isEmpty()) {
            throw new IllegalStateException(
                "No free AI models available"
            );
        }

        return models.get(0);
    }

    public static synchronized void clearCache() {

        cachedModels = List.of();

        lastUpdated = 0;
    }
}
