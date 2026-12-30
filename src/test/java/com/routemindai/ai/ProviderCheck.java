package com.routemindai.ai;

// Run with the compiled test classes, application classes and Gson on the classpath.
public class ProviderCheck {
    private static void expect(int status, String body, String code) throws Exception {
        try {
            OpenRouterClient.readAnswer(status, body);
            throw new AssertionError("Expected " + code);
        } catch (OpenRouterClient.ProviderFailure e) {
            if (!code.equals(e.code) || e.getMessage().contains("private"))
                throw new AssertionError("Incorrect provider failure");
        }
    }

    private static void switching() {
        var pool = new java.util.concurrent.ConcurrentLinkedQueue<String>(
            java.util.List.of("b:free", "c:free", "d:free"));
        long deadline = System.nanoTime() + 5_000_000_000L;
        AgentOrchestrator.Chat chat = (id, instruction, data, timeout) -> {
            if (id.equals("a:free")) throw new OpenRouterClient.ProviderFailure(429);
            if (id.equals("b:free")) throw new OpenRouterClient.ProviderFailure(404);
            return "ok";
        };
        var result = AgentOrchestrator.runAgent("a:free", "test", "synthetic", pool, deadline, chat);
        if (!result.get("analysis").getAsString().equals("ok")
                || !result.get("model").getAsString().equals("c:free")
                || result.getAsJsonArray("attemptedModels").size() != 3 || pool.size() != 1)
            throw new AssertionError("Expected 429 then 404 then success");
        for (int status : new int[]{401, 402, 403, 400}) {
            var denied = AgentOrchestrator.runAgent("a:free", "test", "synthetic", pool, deadline,
                (m, i, d, t) -> { throw new OpenRouterClient.ProviderFailure(status); });
            if (denied.getAsJsonArray("attemptedModels").size() != 1 || pool.size() != 1)
                throw new AssertionError("Retried a permanent failure");
        }
        var exhausted = AgentOrchestrator.runAgent("a:free", "test", "synthetic", pool, deadline,
            (m, i, d, t) -> { throw new OpenRouterClient.ProviderFailure(429); });
        if (exhausted.getAsJsonArray("attemptedModels").size() != 2 || !pool.isEmpty())
            throw new AssertionError("Shared fallback budget exceeded");
        var expired = AgentOrchestrator.runAgent("a:free", "test", "synthetic", pool, 0, chat);
        if (!expired.getAsJsonArray("attemptedModels").isEmpty()) throw new AssertionError("Expired");
    }

    public static void main(String[] args) throws Exception {
        if (!OpenRouterClient.freeId("openrouter/free") || !OpenRouterClient.freeId("sample:free")
                || OpenRouterClient.freeId("openrouter/auto") || OpenRouterClient.freeId("other/free"))
            throw new AssertionError("Expected free-only routing");
        switching();
        expect(404, "private", "MODEL_NOT_FOUND");
        expect(429, "free-models-per-day", "QUOTA");
        expect(429, "private", "RATE_LIMITED");
        expect(401, "private", "INVALID_KEY");
        expect(503, "private", "UNAVAILABLE");
        expect(200, "{\"error\":{\"code\":429}}", "RATE_LIMITED");
        expect(200, "{\"choices\":[{\"error\":{\"code\":403}}]}", "PROVIDER_DENIED");
        if (!OpenRouterClient.readAnswer(200, "{\"choices\":[]}").isEmpty())
            throw new AssertionError("Expected empty response");
        String ok = "{\"choices\":[{\"error\":null,\"message\":{\"content\":\"ok\"}}]}";
        if (!"ok".equals(OpenRouterClient.readAnswer(200, ok))) throw new AssertionError();
        System.out.println("Provider response checks passed");
    }
}
