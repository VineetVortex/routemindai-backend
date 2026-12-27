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

@WebServlet("/api/ports")
public class PortServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(
            HttpServletRequest request,
            HttpServletResponse response)
            throws IOException {

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        List<Map<String, Object>> ports =
                new ArrayList<>();

        String sql = """
            SELECT port_id, port_name, port_code,
                   port_type, city, state, country,
                   latitude, longitude
            FROM public.ports
            ORDER BY port_id
            """;

        try (
            Connection con = DBConnection.getConnection();

            PreparedStatement ps =
                    con.prepareStatement(sql);

            ResultSet rs = ps.executeQuery()
        ) {

            while (rs.next()) {

                Map<String, Object> port =
                        new LinkedHashMap<>();

                port.put("portId",
                        rs.getLong("port_id"));

                port.put("portName",
                        rs.getString("port_name"));

                port.put("portCode",
                        rs.getString("port_code"));

                port.put("portType",
                        rs.getString("port_type"));

                port.put("city",
                        rs.getString("city"));

                port.put("state",
                        rs.getString("state"));

                port.put("country",
                        rs.getString("country"));

                port.put("latitude",
                        rs.getBigDecimal("latitude"));

                port.put("longitude",
                        rs.getBigDecimal("longitude"));

                ports.add(port);
            }

        } catch (SQLException e) {

            log("Unable to fetch ports", e);

            response.setStatus(
                HttpServletResponse.SC_INTERNAL_SERVER_ERROR
            );

            response.getWriter().write(
                "{\"error\":\"Unable to fetch ports\"}"
            );

            return;
        }

        Gson gson = new GsonBuilder()
                .serializeNulls()
                .setPrettyPrinting()
                .create();

        response.getWriter().write(gson.toJson(ports));
    }
}