
package com.routemindai.servlet;

import java.io.IOException;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonParseException;
import com.routemindai.ai.AgentOrchestrator;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@WebServlet("/api/ai/analyze")
public class AIAnalysisServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doPost(
        HttpServletRequest request,
        HttpServletResponse response
    ) throws IOException {

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-store");

        JsonObject result = new JsonObject();

        try {

            var input = JsonParser.parseReader(
                request.getReader()
            );

            if (!input.isJsonObject()) {
                throw new IllegalArgumentException(
                    "JSON object required"
                );
            }

            JsonObject body = input.getAsJsonObject();

            String mode = getValue(
                body, "mode", "quick"
            );

            String data = getValue(
                body, "data", ""
            );

            String model = getValue(
                body, "model", ""
            );

            if (data.isBlank()) {
                throw new IllegalArgumentException(
                    "Analysis data is required"
                );
            }

            result = AgentOrchestrator.analyze(
                mode,
                data,
                model
            );

            if ("ERROR".equals(
                    result.get("status").getAsString())) {

                response.setStatus(502);
            }

        } catch (IllegalArgumentException |
                 JsonParseException e) {

            response.setStatus(400);

            result.addProperty("status", "ERROR");
            result.addProperty("message", e.getMessage());

        } catch (Exception e) {

            response.setStatus(502);

            result.addProperty("status", "ERROR");

            result.addProperty(
                "message",
                "AI analysis temporarily unavailable"
            );

            getServletContext().log(
                "AI analysis failed", e
            );
        }

        response.getWriter().write(result.toString());
    }

    private String getValue(
        JsonObject body,
        String key,
        String defaultValue
    ) {

        if (!body.has(key) || body.get(key).isJsonNull()) {
            return defaultValue;
        }

        if (!body.get(key).isJsonPrimitive()
                || !body.get(key)
                        .getAsJsonPrimitive().isString()) {

            throw new IllegalArgumentException(
                key + " must be a string"
            );
        }

        return body.get(key).getAsString();
    }
}
