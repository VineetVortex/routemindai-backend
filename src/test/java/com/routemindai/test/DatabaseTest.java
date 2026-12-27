package com.routemindai.test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import com.routemindai.config.DBConnection;

public class DatabaseTest {

    public static void main(String[] args) {

        String sql = "SELECT current_database() AS db, "
                   + "current_user AS username";

        try (
            Connection con = DBConnection.getConnection();
            PreparedStatement ps = con.prepareStatement(sql);
            ResultSet rs = ps.executeQuery()
        ) {

            if (rs.next()) {

                System.out.println(
                    "Database Connected Successfully!"
                );

                System.out.println(
                    "Database Name: " + rs.getString("db")
                );

                System.out.println(
                    "Username: " + rs.getString("username")
                );

                System.out.println(
                    "Connection Status: ACTIVE"
                );
            }

        } catch (SQLException e) {

            System.err.println("Database Connection Failed!");

            e.printStackTrace();
        }
    }
}