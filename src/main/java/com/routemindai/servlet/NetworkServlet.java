package com.routemindai.servlet;

import com.google.gson.*;
import com.routemindai.config.DBConnection;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.sql.*;
import java.util.Map;

/** Optional reviewed GIS records, read in a single PostgreSQL snapshot. */
@WebServlet("/api/network")
public final class NetworkServlet extends HttpServlet {
    private static final long serialVersionUID = 1L;
    private static final String SQL = """
        SELECT json_build_object(
          'geometry', COALESCE((SELECT json_agg(json_build_object(
            'routeId', g.route_id, 'sourceCode', s.port_code, 'destinationCode', d.port_code,
            'transportMode', r.transport_mode, 'geometry', g.geometry,
            'geometrySource', g.source_url, 'updatedAt', g.reviewed_at,
            'geometryVerified', true, 'stops', g.stops))
            FROM public.route_geometry g JOIN public.routes r USING(route_id)
            JOIN public.ports s ON s.port_id=r.source_port_id
            JOIN public.ports d ON d.port_id=r.destination_port_id
            WHERE g.source_port_id=r.source_port_id AND g.destination_port_id=r.destination_port_id
              AND g.transport_mode=r.transport_mode), '[]'::json),
          'locations', COALESCE((SELECT json_agg(json_build_object(
            'portId', p.port_id, 'portCode', p.port_code, 'latitude', p.latitude,
            'longitude', p.longitude, 'coordinateSource', c.source_url, 'updatedAt', c.reviewed_at))
            FROM public.port_coordinate_sources c JOIN public.ports p USING(port_id)
            WHERE c.latitude=p.latitude AND c.longitude=p.longitude), '[]'::json))
        """;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse res) throws IOException {
        res.setContentType("application/json");
        res.setCharacterEncoding("UTF-8");
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(SQL)) {
            ps.setQueryTimeout(8);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new SQLException("Missing network result");
                res.getWriter().write(rs.getString(1));
            }
        } catch (SQLException ex) {
            log("Reviewed network unavailable", ex);
            res.setStatus(503);
            res.getWriter().write(new Gson().toJson(Map.of("error",
                "42P01".equals(ex.getSQLState()) ? "GIS migration required" : "Network unavailable")));
        }
    }
}
