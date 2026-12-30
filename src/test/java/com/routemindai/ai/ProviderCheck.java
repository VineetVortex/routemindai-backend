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

    public static void main(String[] args) throws Exception {
        if (!OpenRouterClient.freeId("openrouter/free") || !OpenRouterClient.freeId("sample:free")
                || OpenRouterClient.freeId("openrouter/auto") || OpenRouterClient.freeId("other/free"))
            throw new AssertionError("Expected free-only routing");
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
