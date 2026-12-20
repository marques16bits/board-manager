package br.com.marques.board;

import java.time.LocalDateTime;
import java.util.List;

/** Tipos de dados compartilhados entre a interface, regras e persistência. */
public final class Models {
    private Models() {}

    public enum ColumnType {
        INITIAL("Inicial"), PENDING("Pendente"), FINAL("Final"), CANCELLED("Cancelamento");
        private final String label;
        ColumnType(String label) { this.label = label; }
        public String label() { return label; }
        public boolean terminal() { return this == FINAL || this == CANCELLED; }
    }

    public record ColumnSpec(String name, ColumnType type) {}
    public record Board(long id, String name, LocalDateTime createdAt) {}
    public record BoardColumn(long id, String name, int position, ColumnType type) {}
    public record Card(long id, long columnId, String title, String description,
                       LocalDateTime createdAt, boolean blocked) {}
    public record Movement(long cardId, String columnName, ColumnType type,
                           LocalDateTime enteredAt, LocalDateTime exitedAt) {}
    public record Block(long cardId, String title, LocalDateTime blockedAt, String blockReason,
                        LocalDateTime unblockedAt, String unblockReason) {}
    public record BoardView(Board board, List<BoardColumn> columns, List<Card> cards) {}
    public record TimeReport(BoardView view, List<Movement> movements, LocalDateTime now) {}
    public record BlockReport(Board board, List<Block> blocks, LocalDateTime now) {}
}
