
package com.routemindai.servlet;

import java.io.IOException;

import com.google.gson.JsonObject;
import com.routemindai.ai.OpenRouterClient;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@WebServlet("/api/ai/models")
public class AIModelsServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(
        HttpServletRequest request,
        HttpServletResponse response
    ) throws IOException {

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        JsonObject result = new JsonObject();

        try {

            var models = OpenRouterClient.getFreeModels();

            result.addProperty("status", "SUCCESS");
            result.addProperty("provider", "OpenRouter");
            result.addProperty("totalModels", models.size());
            result.add("models", models);

        } catch (Exception e) {

            response.setStatus(502);

            result.addProperty("status", "ERROR");
            result.addProperty("message", e.getMessage());

            getServletContext().log(
                "OpenRouter model retrieval failed", e
            );
        }

        response.getWriter().write(result.toString());
    }
}
