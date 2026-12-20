package br.com.marques.board;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/** Credenciais ficam fora do código e do repositório Git. */
public record Database(String url, String user, String password) {
    public static Database fromEnvironment() {
        return new Database(
            System.getenv().getOrDefault("DB_URL", "jdbc:mysql://localhost:3306/board_db"),
            System.getenv().getOrDefault("DB_USER", "root"),
            System.getenv().getOrDefault("DB_PASSWORD", "")
        );
    }

    public Connection connect() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    public void initialize() throws SQLException, IOException {
        try (var resource = Database.class.getResourceAsStream("/schema.sql")) {
            if (resource == null) throw new IOException("schema.sql não encontrado.");
            String schema = new String(resource.readAllBytes(), StandardCharsets.UTF_8);
            try (var connection = connect(); var statement = connection.createStatement()) {
                for (String ddl : schema.split(";")) {
                    if (!ddl.isBlank()) statement.execute(ddl);
                }
            }
        }
    }
}
