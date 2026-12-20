-- Execute uma vez em uma conexão administrativa do MySQL 8.0+.
CREATE DATABASE IF NOT EXISTS board_db
    CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
-- A aplicação cria as tabelas ao iniciar. Configure as credenciais via variáveis de ambiente.
