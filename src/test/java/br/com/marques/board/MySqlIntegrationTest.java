package br.com.marques.board;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import java.util.List;
import java.util.UUID;

import static br.com.marques.board.Models.*;
import static org.junit.jupiter.api.Assertions.*;

/** Opcional: executado apenas quando um banco de testes MySQL é configurado. */
@EnabledIfEnvironmentVariable(named = "BOARD_TEST_DB_URL", matches = ".+")
class MySqlIntegrationTest {
    @Test void fullWorkflowPersistsAndDeletesHistory() throws Exception {
        Database database = new Database(System.getenv("BOARD_TEST_DB_URL"),
            System.getenv().getOrDefault("DB_USER", "root"), System.getenv().getOrDefault("DB_PASSWORD", ""));
        database.initialize();
        BoardRepository repo = new BoardRepository(database);
        long board = repo.createBoard("Teste " + UUID.randomUUID(), BoardRules.layout("A fazer", List.of("Em progresso"), "Concluído", "Cancelado"));
        try {
            var cols = repo.getBoard(board).columns();
            assertEquals(4, cols.size());
            long card = repo.createCard(board, "API", "Implementar login");
            long cancelled = repo.createCard(board, "Revisão", "Revisar código");
            repo.blockCard(board, card, "Dependência indisponível");
            assertThrows(IllegalArgumentException.class, () -> repo.moveNext(board, card));
            assertThrows(IllegalArgumentException.class, () -> repo.cancelCard(board, card));
            assertNull(repo.blockReport(board).blocks().getFirst().unblockedAt());
            repo.unblockCard(board, card, "Dependência entregue");
            repo.moveNext(board, card);
            repo.moveNext(board, card);
            assertThrows(IllegalArgumentException.class, () -> repo.cancelCard(board, card));
            repo.cancelCard(board, cancelled);
            assertThrows(IllegalArgumentException.class, () -> repo.moveNext(board, cancelled));

            // Uma nova instância do repositório confirma que os dados estão no MySQL, não na memória.
            BoardRepository reopened = new BoardRepository(database);
            var view = reopened.getBoard(board);
            assertEquals(2, view.cards().size());
            assertEquals(cols.get(2).id(), view.cards().stream().filter(c -> c.id() == card).findFirst().orElseThrow().columnId());
            assertEquals(cols.get(3).id(), view.cards().stream().filter(c -> c.id() == cancelled).findFirst().orElseThrow().columnId());
            assertFalse(view.cards().stream().filter(c -> c.id() == card).findFirst().orElseThrow().blocked());
            var history = reopened.timeReport(board).movements().stream().filter(m -> m.cardId() == card).toList();
            assertEquals(List.of(ColumnType.INITIAL, ColumnType.PENDING, ColumnType.FINAL), history.stream().map(Movement::type).toList());
            assertEquals(history.get(0).exitedAt(), history.get(1).enteredAt());
            assertEquals(history.get(1).exitedAt(), history.get(2).enteredAt());
            assertNull(history.get(2).exitedAt());
            var block = reopened.blockReport(board).blocks().getFirst();
            assertEquals("Dependência indisponível", block.blockReason());
            assertEquals("Dependência entregue", block.unblockReason());
            assertNotNull(block.unblockedAt());
            assertTrue(Reports.timeReport(reopened.timeReport(board)).contains("CONCLUÍDO"));
        } finally {
            repo.deleteBoard(board);
        }
        assertThrows(IllegalArgumentException.class, () -> repo.getBoard(board));
    }
}
