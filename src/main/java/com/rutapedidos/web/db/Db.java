package com.rutapedidos.web.db;

import com.rutapedidos.web.config.AppConfig;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

public final class Db {
    private Db() {}

    /** Tomcat puede inicializar DriverManager antes que el classloader web.
     * Registrar el controlador explicitamente evita 'No suitable driver'. */
    public static void loadDriver() throws SQLException {
        try {
            Class.forName("com.microsoft.sqlserver.jdbc.SQLServerDriver", true,
                    Db.class.getClassLoader());
        } catch (ClassNotFoundException | LinkageError ex) {
            throw new SQLException("No se encontro el controlador JDBC de SQL Server en "
                    + "WEB-INF/lib. Ejecuta Clean and Build del proyecto Maven y "
                    + "comprueba que mssql-jdbc este dentro del WAR.", ex);
        }
    }

    public static Connection open() throws SQLException {
        if (AppConfig.dbPassword().isBlank()) {
            throw new SQLException("Falta configurar RUTAPEDIDOS_DB_PASSWORD en el entorno de Tomcat.");
        }
        loadDriver();
        return DriverManager.getConnection(
                AppConfig.get("db.url"), AppConfig.get("db.user"), AppConfig.dbPassword());
    }
    public static long id(Connection connection) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("SELECT NEXT VALUE FOR dbo.RutaPedidosIdSeq");
             ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) throw new SQLException("No se pudo generar el identificador.");
            return rs.getLong(1);
        }
    }
}
