
package com.routemindai.servlet;

import com.routemindai.config.DBConnection;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

import java.security.*;
import java.util.*;

public final class Accounts {

    // Provisioning only. An unset allowlist authorizes nobody.
    private static boolean allowed(String username) {
        String configured = System.getenv("ROUTEMIND_ADMIN_USERS");
        return configured != null && !username.isBlank()
            && Arrays.stream(configured.split(","))
                .limit(2)
                .map(String::trim)
                .anyMatch(username::equals);
    }
    static byte[] derive(
            char[] password,
            byte[] salt
    ) throws GeneralSecurityException {

        var spec = new PBEKeySpec(
            password,
            salt,
            600000,
            256
        );

        try {

            return SecretKeyFactory
                .getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec)
                .getEncoded();

        } finally {

            spec.clearPassword();
            Arrays.fill(password, ' ');
        }
    }

    public static void main(String[] args)
            throws Exception {

        if (args.length != 2) {

            throw new IllegalArgumentException(
                "Provide username and ADMIN role"
            );
        }

        String username = args[0];
        String role = args[1];

        if (!allowed(username)) {

            throw new IllegalArgumentException(
                "This account is not authorized"
            );
        }

        if (!"ADMIN".equals(role)) {

            throw new IllegalArgumentException(
                "Only ADMIN role is allowed"
            );
        }

        var console = System.console();

        if (console == null) {

            throw new IllegalStateException(
                "Run this program in a terminal"
            );
        }

        char[] password = console.readPassword(
            "New password (at least 15 characters): "
        );

        if (password == null
                || password.length < 15
                || password.length > 128) {

            if (password != null) {
                Arrays.fill(password, ' ');
            }

            throw new IllegalArgumentException(
                "Password must contain 15 to 128 characters"
            );
        }

        char[] confirm = console.readPassword(
            "Confirm password: "
        );

        boolean matches = Arrays.equals(password, confirm);

        if (confirm != null) {
            Arrays.fill(confirm, ' ');
        }

        if (!matches) {

            Arrays.fill(password, ' ');

            throw new IllegalArgumentException(
                "Passwords do not match"
            );
        }

        byte[] salt = new byte[16];

        new SecureRandom().nextBytes(salt);

        byte[] hash = derive(password, salt);

        try (
            var c = DBConnection.getConnection();

            var p = c.prepareStatement("""
                INSERT INTO public.rma_users
                (username, role, salt, password_hash, enabled)
                VALUES (?, ?, ?, ?, true)
                """)
        ) {

            p.setString(1, username);
            p.setString(2, role);
            p.setBytes(3, salt);
            p.setBytes(4, hash);

            if (p.executeUpdate() != 1) {

                throw new IllegalStateException(
                    "Account creation failed"
                );
            }

            System.out.println(
                "Account created successfully!"
            );

            System.out.println("Username: " + username);
            System.out.println("Role: " + role);

        } finally {

            Arrays.fill(hash, (byte) 0);
        }
    }
}
