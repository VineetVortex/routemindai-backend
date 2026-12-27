package com.routemindai.servlet;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import com.google.gson.Gson;
import com.routemindai.config.DBConnection;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.util.LinkedHashMap;
import java.util.Map;

@WebServlet("/api/health")
public class HealthServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(
            HttpServletRequest request,
            HttpServletResponse response)
            throws IOException {

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        Map<String, String> result = new LinkedHashMap<>();

        result.put("application", "RouteMindAI");
        result.put("backend", "UP");

        String sql = "SELECT current_database() AS db";

        try (
            Connection con = DBConnection.getConnection();
            PreparedStatement ps = con.prepareStatement(sql);
            ResultSet rs = ps.executeQuery()
        ) {

            if (!rs.next()) {
                throw new SQLException("No database result");
            }

            result.put("database", "CONNECTED");
            result.put("databaseName", rs.getString("db"));
            result.put("status", "HEALTHY");

            response.setStatus(HttpServletResponse.SC_OK);

        } catch (SQLException e) {

            log("Database connection failed", e);

            result.put("database", "DISCONNECTED");
            result.put("status", "UNHEALTHY");

            response.setStatus(
                HttpServletResponse.SC_SERVICE_UNAVAILABLE
            );
        }

        Gson gson = new Gson();

        response.getWriter().write(gson.toJson(result));
    }
}