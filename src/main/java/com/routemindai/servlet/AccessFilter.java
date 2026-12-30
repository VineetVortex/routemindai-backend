
package com.routemindai.servlet;

import com.routemindai.config.DBConnection;
import jakarta.servlet.*;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.*;

import java.io.IOException;
import java.sql.SQLException;
import java.net.InetAddress;

@WebFilter(urlPatterns = {
    "/api/inventory",
    "/api/shipments/*",
    "/api/session",
    "/api/ai/*"
})
public final class AccessFilter extends HttpFilter {

    private static final long serialVersionUID = 1L;

    private final AccessFilter.Connections database;

    public AccessFilter() {
        this(DBConnection::getConnection);
    }

    AccessFilter(AccessFilter.Connections database) {
        this.database = database;
    }

    interface Connections {
        java.sql.Connection open() throws SQLException;
    }

    static void fail(
            HttpServletResponse res,
            int code,
            String message) throws IOException {

        res.setStatus(code);

        res.getWriter().write(
            "{\"error\":\"" + message + "\"}"
        );
    }

    @Override
    protected void doFilter(
            HttpServletRequest req,
            HttpServletResponse res,
            FilterChain chain)
            throws ServletException, IOException {

        res.setContentType(
            "application/json;charset=UTF-8"
        );

        res.setHeader("Cache-Control", "no-store");

        boolean cloud = Boolean.parseBoolean(System.getenv("ROUTEMIND_CLOUD"));
        boolean trusted;
        if (cloud) {
            String key = System.getenv("PROXY_SECRET");
            String supplied = req.getHeader("X-RouteMind-Proxy");
            trusted = key != null && key.length() >= 32 && supplied != null
                && java.security.MessageDigest.isEqual(
                    key.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                    supplied.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } else {
            trusted = InetAddress.getByName(req.getRemoteAddr()).isLoopbackAddress();
        }
        if (!trusted || "cross-site".equals(req.getHeader("Sec-Fetch-Site"))) {
            fail(res, 403, "Untrusted request");
            return;
        }
        var session = req.getSession(false);

        String path = req.getServletPath();

        boolean profile = "/api/session".equals(path);

        boolean read = "GET".equals(req.getMethod());

        boolean aiEndpoint =
            path.startsWith("/api/ai/");

        boolean enabled;

        String role = null;

        // PostgreSQL account verification
        try (
            var c = database.open();

            var p = c.prepareStatement("""
                SELECT EXISTS(
                    SELECT FROM public.rma_users
                ), role, username
                FROM (SELECT 1) x
                LEFT JOIN public.rma_users u
                ON u.id=? AND u.enabled
                """)
        ) {

            var id = session == null
                ? null
                : session.getAttribute("uid");

            p.setObject(1, id);

            try (var rs = p.executeQuery()) {

                rs.next();

                enabled = rs.getBoolean(1);
                role = rs.getString(2);

                if (role != null) {

                    req.setAttribute(
                        "username",
                        rs.getString(3)
                    );

                    if ("CUSTOMER".equals(role)) {
                        req.setAttribute("customer", id);
                    }
                }
            }

        } catch (SQLException e) {

            fail(
                res,
                503,
                "Account database unavailable"
            );

            return;
        }

        if (cloud && !enabled) {
            fail(res, 503, "Administrator setup required");
            return;
        }

        // Require accounts for AI access
        if (aiEndpoint && !enabled) {

            fail(
                res,
                403,
                "Configure user accounts before using AI"
            );

            return;
        }

        if (enabled) {

            // Authentication verification
            if (role == null && !profile) {

                fail(res, 401, "Login required");
                return;
            }

            // CSRF protection
            if (!read) {

                if (profile &&
                    "POST".equals(req.getMethod())) {

                    if (!"login".equals(
                            req.getHeader("X-RouteMind"))) {

                        fail(
                            res,
                            403,
                            "Missing login header"
                        );

                        return;
                    }

                } else if (
                    session == null
                    || req.getHeader("X-CSRF-Token") == null
                    || !req.getHeader("X-CSRF-Token")
                        .equals(session.getAttribute("csrf"))
                ) {

                    fail(
                        res,
                        403,
                        "Refresh expired session"
                    );

                    return;
                }
            }

            // AI-specific role permissions
            if (aiEndpoint) {

                boolean aiPermitted = switch (role) {

                    case "ADMIN",
                         "LOGISTICS_MANAGER",
                         "WAREHOUSE_MANAGER" -> true;

                    case "CUSTOMER" ->
                        read && "/api/ai/models".equals(path);

                    default -> false;
                };

                if (!aiPermitted) {

                    fail(
                        res,
                        403,
                        "Role does not permit AI operation"
                    );

                    return;
                }

            } else if (!profile) {

                // Existing inventory and shipment permissions
                boolean inventory =
                    "/api/inventory".equals(path);

                boolean permitted = switch (role) {

                    case "ADMIN" -> true;

                    case "CUSTOMER" ->
                        read
                        && !inventory
                        && !"true".equals(
                            req.getParameter("demo")
                        );

                    case "LOGISTICS_MANAGER" ->
                        read || !inventory;

                    case "WAREHOUSE_MANAGER" ->
                        read || inventory;

                    default -> false;
                };

                if (!permitted) {

                    fail(
                        res,
                        403,
                        "Role does not permit this operation"
                    );

                    return;
                }
            }
        }

        req.setAttribute(
            "role",
            !enabled
                ? "LOCAL"
                : role == null
                    ? "GUEST"
                    : role
        );

        chain.doFilter(req, res);
    }
}
