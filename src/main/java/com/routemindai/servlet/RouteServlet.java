package com.routemindai.servlet;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.routemindai.config.DBConnection;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@WebServlet("/api/routes")
public class RouteServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(
            HttpServletRequest request,
            HttpServletResponse response)
            throws IOException {

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        List<Map<String, Object>> routes =
                new ArrayList<>();

        String sql = """
            SELECT
                r.route_id,

                s.port_name AS source_port,
                s.port_code AS source_code,
                s.latitude AS source_latitude,
                s.longitude AS source_longitude,

                d.port_name AS destination_port,
                d.port_code AS destination_code,
                d.latitude AS destination_latitude,
                d.longitude AS destination_longitude,

                r.transport_mode,
                r.distance_km,
                r.estimated_hours,
                r.estimated_cost_inr,
                r.is_active

            FROM public.routes r

            JOIN public.ports s
                ON r.source_port_id = s.port_id

            JOIN public.ports d
                ON r.destination_port_id = d.port_id

            ORDER BY r.route_id
            """;

        try (
            Connection con = DBConnection.getConnection();

            PreparedStatement ps =
                    con.prepareStatement(sql);

            ResultSet rs = ps.executeQuery()
        ) {

            while (rs.next()) {

                Map<String, Object> route =
                        new LinkedHashMap<>();

                route.put("routeId",
                        rs.getLong("route_id"));

                route.put("sourcePort",
                        rs.getString("source_port"));

                route.put("sourceCode",
                        rs.getString("source_code"));

                route.put("sourceLatitude",
                        rs.getBigDecimal("source_latitude"));

                route.put("sourceLongitude",
                        rs.getBigDecimal("source_longitude"));

                route.put("destinationPort",
                        rs.getString("destination_port"));

                route.put("destinationCode",
                        rs.getString("destination_code"));

                route.put("destinationLatitude",
                        rs.getBigDecimal("destination_latitude"));

                route.put("destinationLongitude",
                        rs.getBigDecimal("destination_longitude"));

                route.put("transportMode",
                        rs.getString("transport_mode"));

                route.put("distanceKm",
                        rs.getBigDecimal("distance_km"));

                route.put("estimatedHours",
                        rs.getBigDecimal("estimated_hours"));

                route.put("estimatedCostINR",
                        rs.getBigDecimal("estimated_cost_inr"));

                route.put("isActive",
                        rs.getBoolean("is_active"));

                routes.add(route);
            }

        } catch (SQLException e) {

            log("Unable to fetch routes", e);

            response.setStatus(
                HttpServletResponse.SC_INTERNAL_SERVER_ERROR
            );

            response.getWriter().write(
                "{\"error\":\"Unable to fetch routes\"}"
            );

            return;
        }

        Gson gson = new GsonBuilder()
                .serializeNulls()
                .setPrettyPrinting()
                .create();

        response.getWriter().write(gson.toJson(routes));
    }
}