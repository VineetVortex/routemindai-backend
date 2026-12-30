
package com.routemindai.ai;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

public class OpenRouterClient {

    private static final String BASE_URL =
        "https://openrouter.ai/api/v1";

    private static final HttpClient CLIENT =
        HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    private static String getApiKey() {
        String key = System.getenv("OPENROUTER_API_KEY");

        if (key == null || key.isBlank()) {
            throw new IllegalStateException(
                "OpenRouter API key not configured"
            );
        }

        return key;
    }

    public static boolean isConfigured() {
        String key = System.getenv("OPENROUTER_API_KEY");
        return key != null && !key.isBlank();
    }

    public static JsonArray getFreeModels() throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create(BASE_URL + "/models"))
            .header("Authorization", "Bearer " + getApiKey())
            .timeout(Duration.ofSeconds(30))
            .GET()
            .build();

        HttpResponse<String> response = CLIENT.send(
            request,
            HttpResponse.BodyHandlers.ofString()
        );

        if (response.statusCode() != 200) {
            throw new IllegalStateException(
                "OpenRouter HTTP Error: " + response.statusCode()
            );
        }

        JsonArray models = JsonParser
            .parseString(response.body())
            .getAsJsonObject()
            .getAsJsonArray("data");

        JsonArray freeModels = new JsonArray();

        for (var item : models) {
            JsonObject model = item.getAsJsonObject();

            if (model.get("id").getAsString().endsWith(":free")) {
                freeModels.add(model);
            }
        }

        return freeModels;
    }

    public static String chat(
        String model,
        String systemPrompt,
        String userPrompt
    ) throws Exception {

        if (model == null || !model.endsWith(":free")) {
            throw new IllegalArgumentException(
                "Only free models are allowed"
            );
        }

        JsonArray messages = new JsonArray();

        JsonObject system = new JsonObject();
        system.addProperty("role", "system");
        system.addProperty("content", systemPrompt);
        messages.add(system);

        JsonObject user = new JsonObject();
        user.addProperty("role", "user");
        user.addProperty("content", userPrompt);
        messages.add(user);

        JsonObject body = new JsonObject();
        body.addProperty("model", model);
        body.addProperty("temperature", 0.3);
        body.addProperty("max_tokens", 1000);
        body.add("messages", messages);

        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create(BASE_URL + "/chat/completions"))
            .header("Authorization", "Bearer " + getApiKey())
            .header("Content-Type", "application/json")
            .header("X-Title", "RouteMindAI")
            .timeout(Duration.ofSeconds(90))
            .POST(HttpRequest.BodyPublishers.ofString(
                body.toString()
            ))
            .build();

        HttpResponse<String> response = CLIENT.send(
            request,
            HttpResponse.BodyHandlers.ofString()
        );

        if (response.statusCode() != 200) {
            throw new IllegalStateException(
                "OpenRouter HTTP Error: " + response.statusCode()
            );
        }

        return JsonParser.parseString(response.body())
            .getAsJsonObject()
            .getAsJsonArray("choices")
            .get(0)
            .getAsJsonObject()
            .getAsJsonObject("message")
            .get("content")
            .getAsString();
    }
}
