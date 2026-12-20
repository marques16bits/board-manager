package br.com.marques.board;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static br.com.marques.board.Models.*;

/** Persistência JDBC. As mutações são atômicas e mantêm o histórico consistente. */
public final class BoardRepository {
    private final Database database;

    public BoardRepository(Database database) { this.database = database; }

    public List<Board> listBoards() throws SQLException {
        try (var c = database.connect()) {
            return query(c, "SELECT id, name, created_at FROM boards ORDER BY id", BoardRepository::board);
        }
    }

    public long createBoard(String name, List<ColumnSpec> columns) throws SQLException {
        String cleanName = BoardRules.required(name, 120, "Nome do board");
        BoardRules.validateLayout(columns);
        List<ColumnSpec> layout = List.copyOf(columns);
        return transaction(c -> {
            long id = insert(c, "INSERT INTO boards(name, created_at) VALUES (?, ?)", cleanName, now(c));
            for (int i = 0; i < layout.size(); i++) {
                ColumnSpec column = layout.get(i);
                update(c, "INSERT INTO board_columns(board_id, name, position_no, column_type) VALUES (?, ?, ?, ?)",
                    id, column.name().strip(), i, column.type().name());
            }
            return id;
        });
    }

    public void deleteBoard(long boardId) throws SQLException {
        transaction(c -> {
            lockBoard(c, boardId);
            // O histórico pertence aos cards: excluir o board remove seus dados dependentes.
            update(c, "DELETE FROM card_blocks WHERE card_id IN (SELECT id FROM cards WHERE board_id = ?)", boardId);
            update(c, "DELETE FROM card_movements WHERE card_id IN (SELECT id FROM cards WHERE board_id = ?)", boardId);
            update(c, "DELETE FROM cards WHERE board_id = ?", boardId);
            update(c, "DELETE FROM board_columns WHERE board_id = ?", boardId);
            update(c, "DELETE FROM boards WHERE id = ?", boardId);
            return null;
        });
    }

    public BoardView getBoard(long boardId) throws SQLException {
        return transaction(c -> view(c, lockBoard(c, boardId)));
    }

    public long createCard(long boardId, String title, String description) throws SQLException {
        String cleanTitle = BoardRules.required(title, 160, "Título");
        String cleanDescription = BoardRules.required(description, 5000, "Descrição");
        return transaction(c -> {
            lockBoard(c, boardId);
            BoardColumn initial = columns(c, boardId).getFirst();
            if (initial.type() != ColumnType.INITIAL) throw new SQLException("Coluna inicial ausente.");
            LocalDateTime time = now(c);
            long cardId = insert(c, "INSERT INTO cards(board_id, column_id, title, description, created_at) VALUES (?, ?, ?, ?, ?)",
                boardId, initial.id(), cleanTitle, cleanDescription, time);
            openMovement(c, cardId, initial.id(), time);
            return cardId;
        });
    }

    public void moveNext(long boardId, long cardId) throws SQLException { move(boardId, cardId, false); }
    public void cancelCard(long boardId, long cardId) throws SQLException { move(boardId, cardId, true); }

    private void move(long boardId, long cardId, boolean cancel) throws SQLException {
        transaction(c -> {
            lockBoard(c, boardId);
            Card card = findCard(c, boardId, cardId);
            BoardColumn target = BoardRules.destination(columns(c, boardId), card, cancel);
            LocalDateTime time = now(c);
            int closed = update(c, "UPDATE card_movements SET exited_at = ? WHERE card_id = ? AND exited_at IS NULL", time, cardId);
            requireOne(closed, "Histórico de movimentação inconsistente.");
            requireOne(update(c, "UPDATE cards SET column_id = ? WHERE id = ?", target.id(), cardId), "Card não atualizado.");
            openMovement(c, cardId, target.id(), time);
            return null;
        });
    }

    public void blockCard(long boardId, long cardId, String reason) throws SQLException {
        String cleanReason = BoardRules.required(reason, 2000, "Motivo do bloqueio");
        transaction(c -> {
            lockBoard(c, boardId);
            Card card = findCard(c, boardId, cardId);
            BoardColumn column = columns(c, boardId).stream().filter(col -> col.id() == card.columnId())
                .findFirst().orElseThrow(() -> new SQLException("Coluna do card não encontrada."));
            BoardRules.validateBlock(card, column, cleanReason);
            update(c, "INSERT INTO card_blocks(card_id, blocked_at, block_reason) VALUES (?, ?, ?)", cardId, now(c), cleanReason);
            requireOne(update(c, "UPDATE cards SET blocked = TRUE WHERE id = ?", cardId), "Card não atualizado.");
            return null;
        });
    }

    public void unblockCard(long boardId, long cardId, String reason) throws SQLException {
        String cleanReason = BoardRules.required(reason, 2000, "Motivo do desbloqueio");
        transaction(c -> {
            lockBoard(c, boardId);
            Card card = findCard(c, boardId, cardId);
            BoardRules.validateUnblock(card, cleanReason);
            int closed = update(c, "UPDATE card_blocks SET unblocked_at = ?, unblock_reason = ? WHERE card_id = ? AND unblocked_at IS NULL",
                now(c), cleanReason, cardId);
            requireOne(closed, "Histórico de bloqueio inconsistente.");
            requireOne(update(c, "UPDATE cards SET blocked = FALSE WHERE id = ?", cardId), "Card não atualizado.");
            return null;
        });
    }

    public TimeReport timeReport(long boardId) throws SQLException {
        return transaction(c -> {
            BoardView boardView = view(c, lockBoard(c, boardId));
            List<Movement> history = query(c, """
                SELECT m.card_id, col.name, col.column_type, m.entered_at, m.exited_at
                FROM card_movements m JOIN cards ca ON ca.id = m.card_id
                JOIN board_columns col ON col.id = m.column_id
                WHERE ca.board_id = ? ORDER BY m.card_id, m.id
                """, rs -> new Movement(rs.getLong("card_id"), rs.getString("name"),
                    ColumnType.valueOf(rs.getString("column_type")), date(rs, "entered_at"), date(rs, "exited_at")), boardId);
            return new TimeReport(boardView, history, now(c));
        });
    }

    public BlockReport blockReport(long boardId) throws SQLException {
        return transaction(c -> {
            Board board = lockBoard(c, boardId);
            List<Block> history = query(c, """
                SELECT b.card_id, ca.title, b.blocked_at, b.block_reason, b.unblocked_at, b.unblock_reason
                FROM card_blocks b JOIN cards ca ON ca.id = b.card_id
                WHERE ca.board_id = ? ORDER BY b.card_id, b.id
                """, rs -> new Block(rs.getLong("card_id"), rs.getString("title"), date(rs, "blocked_at"),
                    rs.getString("block_reason"), date(rs, "unblocked_at"), rs.getString("unblock_reason")), boardId);
            return new BlockReport(board, history, now(c));
        });
    }

    private BoardView view(Connection c, Board board) throws SQLException {
        return new BoardView(board, columns(c, board.id()), query(c,
            "SELECT id, column_id, title, description, created_at, blocked FROM cards WHERE board_id = ? ORDER BY id",
            BoardRepository::card, board.id()));
    }

    // O lock por board serializa as mutações do mesmo board, inclusive exclusão e relatórios.
    private Board lockBoard(Connection c, long id) throws SQLException {
        return query(c, "SELECT id, name, created_at FROM boards WHERE id = ? FOR UPDATE", BoardRepository::board, id)
            .stream().findFirst().orElseThrow(() -> new IllegalArgumentException("Board não encontrado."));
    }

    private Card findCard(Connection c, long boardId, long cardId) throws SQLException {
        return query(c, "SELECT id, column_id, title, description, created_at, blocked FROM cards WHERE id = ? AND board_id = ?",
            BoardRepository::card, cardId, boardId).stream().findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Card não encontrado neste board."));
    }

    private List<BoardColumn> columns(Connection c, long boardId) throws SQLException {
        return query(c, "SELECT id, name, position_no, column_type FROM board_columns WHERE board_id = ? ORDER BY position_no",
            rs -> new BoardColumn(rs.getLong("id"), rs.getString("name"), rs.getInt("position_no"),
                ColumnType.valueOf(rs.getString("column_type"))), boardId);
    }

    private static Board board(ResultSet rs) throws SQLException {
        return new Board(rs.getLong("id"), rs.getString("name"), date(rs, "created_at"));
    }
    private static Card card(ResultSet rs) throws SQLException {
        return new Card(rs.getLong("id"), rs.getLong("column_id"), rs.getString("title"),
            rs.getString("description"), date(rs, "created_at"), rs.getBoolean("blocked"));
    }
    private static LocalDateTime date(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, LocalDateTime.class);
    }
    private static LocalDateTime now(Connection c) throws SQLException {
        return query(c, "SELECT UTC_TIMESTAMP(6) AS instant_utc", rs -> date(rs, "instant_utc")).getFirst();
    }
    private static void openMovement(Connection c, long cardId, long columnId, LocalDateTime time) throws SQLException {
        update(c, "INSERT INTO card_movements(card_id, column_id, entered_at) VALUES (?, ?, ?)", cardId, columnId, time);
    }
    private static void requireOne(int rows, String message) throws SQLException {
        if (rows != 1) throw new SQLException(message);
    }

    @FunctionalInterface private interface RowMapper<T> { T map(ResultSet rs) throws SQLException; }
    @FunctionalInterface private interface SqlWork<T> { T run(Connection c) throws SQLException; }

    private static void bind(PreparedStatement statement, Object... values) throws SQLException {
        for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
    }
    private static <T> List<T> query(Connection c, String sql, RowMapper<T> mapper, Object... values) throws SQLException {
        try (var statement = c.prepareStatement(sql)) {
            bind(statement, values);
            try (var rs = statement.executeQuery()) {
                List<T> result = new ArrayList<>();
                while (rs.next()) result.add(mapper.map(rs));
                return List.copyOf(result);
            }
        }
    }
    private static int update(Connection c, String sql, Object... values) throws SQLException {
        try (var statement = c.prepareStatement(sql)) {
            bind(statement, values);
            return statement.executeUpdate();
        }
    }
    private static long insert(Connection c, String sql, Object... values) throws SQLException {
        try (var statement = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bind(statement, values);
            requireOne(statement.executeUpdate(), "Falha ao inserir registro.");
            try (var keys = statement.getGeneratedKeys()) {
                if (keys.next()) return keys.getLong(1);
                throw new SQLException("ID gerado não encontrado.");
            }
        }
    }
    private <T> T transaction(SqlWork<T> work) throws SQLException {
        try (var c = database.connect()) {
            c.setAutoCommit(false);
            try {
                T result = work.run(c);
                c.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                try { c.rollback(); } catch (SQLException rollbackError) { e.addSuppressed(rollbackError); }
                throw e;
            }
        }
    }
}
