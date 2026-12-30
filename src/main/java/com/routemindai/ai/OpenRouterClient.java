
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

    // Only pass stable categories to callers. Provider bodies may contain prompt data.
    static final class ProviderFailure extends Exception {
        private static final long serialVersionUID = 1L;
        final String code;

        ProviderFailure(int status) {
            super("OpenRouter HTTP " + status);
            code = switch (status) {
                case 404 -> "MODEL_NOT_FOUND";
                case 429 -> "RATE_LIMITED";
                case 401 -> "INVALID_KEY";
                case 402 -> "QUOTA";
                case 403 -> "PROVIDER_DENIED";
                case 400, 413, 422 -> "REQUEST_REJECTED";
                case 408, 504 -> "TIMEOUT";
                default -> "UNAVAILABLE";
            };
        }
    }

    static boolean freeId(String id) {
        return id != null && (id.endsWith(":free") || "openrouter/free".equals(id));
    }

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

            String id = model.get("id").getAsString();
            var architecture = model.getAsJsonObject("architecture");
            if (architecture != null && architecture.has("output_modalities")
                    && !architecture.getAsJsonArray("output_modalities")
                        .contains(new com.google.gson.JsonPrimitive("text"))) continue;
            if (freeId(id) && !id.contains("toolcall")) {
                freeModels.add(model);
            }
        }

        return freeModels;
    }

    public static String chat(
        String model,
        String systemPrompt,
        String userPrompt,
        Duration timeout
    ) throws Exception {

        if (!freeId(model)) {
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
            .timeout(timeout)
            .POST(HttpRequest.BodyPublishers.ofString(
                body.toString()
            ))
            .build();

        HttpResponse<String> response = CLIENT.send(
            request,
            HttpResponse.BodyHandlers.ofString()
        );

        return readAnswer(response.statusCode(), response.body());
    }

    static String readAnswer(int status, String body) throws ProviderFailure {
        if (status == 429) {
            String reason = body.toLowerCase(java.util.Locale.ROOT);
            if (reason.contains("free-models-per-day") || reason.contains("daily limit")
                    || reason.contains("daily quota")) throw new ProviderFailure(402);
        }
        if (status != 200) throw new ProviderFailure(status);
        JsonObject json = JsonParser.parseString(body).getAsJsonObject();
        if (json.has("error") && !json.get("error").isJsonNull()) throw failure(json);
        JsonArray choices = json.getAsJsonArray("choices");
        if (choices == null || choices.isEmpty()) return "";
        JsonObject choice = choices.get(0).getAsJsonObject();
        if (choice.has("error") && !choice.get("error").isJsonNull()) throw failure(choice);
        if (!choice.has("message") || !choice.get("message").isJsonObject()) return "";
        var text = choice.getAsJsonObject("message").get("content");
        return text != null && text.isJsonPrimitive() && text.getAsJsonPrimitive().isString()
            ? text.getAsString() : "";
    }

    private static ProviderFailure failure(JsonObject json) {
        var error = json.get("error");
        if (error.isJsonObject()) {
            var code = error.getAsJsonObject().get("code");
            if (code != null && code.isJsonPrimitive() && code.getAsString().matches("[0-9]{3}"))
                return new ProviderFailure(Integer.parseInt(code.getAsString()));
        }
        return new ProviderFailure(502);
    }
}
