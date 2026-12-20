package br.com.marques.board;

import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static br.com.marques.board.Models.*;
import static org.junit.jupiter.api.Assertions.*;

class BoardRulesTest {
    private final LocalDateTime start = LocalDateTime.of(2026, 1, 1, 12, 0);
    private final BoardColumn initial = new BoardColumn(1, "A fazer", 0, ColumnType.INITIAL);
    private final BoardColumn pending = new BoardColumn(2, "Em progresso", 1, ColumnType.PENDING);
    private final BoardColumn finalColumn = new BoardColumn(3, "Concluído", 2, ColumnType.FINAL);
    private final BoardColumn cancelled = new BoardColumn(4, "Cancelado", 3, ColumnType.CANCELLED);
    private final List<BoardColumn> columns = List.of(initial, pending, finalColumn, cancelled);

    private Card card(long column, boolean blocked) { return new Card(7, column, "API", "Criar API", start, blocked); }

    @Test void minimumThreeColumns() {
        var layout = BoardRules.layout("A", List.of(), "F", "C");
        assertEquals(List.of(ColumnType.INITIAL, ColumnType.FINAL, ColumnType.CANCELLED), layout.stream().map(ColumnSpec::type).toList());
        assertDoesNotThrow(() -> BoardRules.validateLayout(layout));
    }
    @Test void multiplePendingColumns() {
        var layout = BoardRules.layout("A", List.of("P1", "P2", "P3"), "F", "C");
        assertEquals(6, layout.size());
        assertDoesNotThrow(() -> BoardRules.validateLayout(layout));
    }
    @Test void rejectsInvalidLayout() {
        assertThrows(IllegalArgumentException.class, () -> BoardRules.validateLayout(List.of(new ColumnSpec("A", ColumnType.INITIAL))));
        assertThrows(IllegalArgumentException.class, () -> BoardRules.validateLayout(List.of(new ColumnSpec("A", ColumnType.INITIAL), new ColumnSpec("B", ColumnType.INITIAL), new ColumnSpec("F", ColumnType.FINAL), new ColumnSpec("C", ColumnType.CANCELLED))));
        assertThrows(IllegalArgumentException.class, () -> BoardRules.validateLayout(List.of(new ColumnSpec("A", ColumnType.INITIAL), new ColumnSpec("C", ColumnType.CANCELLED), new ColumnSpec("F", ColumnType.FINAL))));
    }
    @Test void nextColumnCannotBeSkipped() {
        assertEquals(pending, BoardRules.destination(columns, card(1, false), false));
        assertEquals(finalColumn, BoardRules.destination(columns, card(2, false), false));
    }
    @Test void directCancellation() {
        assertEquals(cancelled, BoardRules.destination(columns, card(1, false), true));
        assertEquals(cancelled, BoardRules.destination(columns, card(2, false), true));
    }
    @Test void blockedCannotMoveOrCancel() {
        assertThrows(IllegalArgumentException.class, () -> BoardRules.destination(columns, card(1, true), false));
        assertThrows(IllegalArgumentException.class, () -> BoardRules.destination(columns, card(1, true), true));
    }
    @Test void terminalCardsCannotMoveOrCancel() {
        for (long column : List.of(3L, 4L)) {
            assertThrows(IllegalArgumentException.class, () -> BoardRules.destination(columns, card(column, false), false));
            assertThrows(IllegalArgumentException.class, () -> BoardRules.destination(columns, card(column, false), true));
        }
    }
    @Test void requiresReasonsAndCorrectBlockState() {
        assertDoesNotThrow(() -> BoardRules.validateBlock(card(1, false), initial, "Dependência"));
        assertDoesNotThrow(() -> BoardRules.validateUnblock(card(1, true), "Resolvido"));
        assertThrows(IllegalArgumentException.class, () -> BoardRules.validateBlock(card(1, false), initial, " "));
        assertThrows(IllegalArgumentException.class, () -> BoardRules.validateBlock(card(1, true), initial, "Dependência"));
        assertThrows(IllegalArgumentException.class, () -> BoardRules.validateBlock(card(3, false), finalColumn, "Dependência"));
        assertThrows(IllegalArgumentException.class, () -> BoardRules.validateUnblock(card(1, true), ""));
        assertThrows(IllegalArgumentException.class, () -> BoardRules.validateUnblock(card(1, false), "Resolvido"));
    }
    @Test void reportStopsClockWhenCardReachesFinal() {
        Board board = new Board(5, "Projeto", start);
        var view = new BoardView(board, columns, List.of(card(3, false)));
        var report = new TimeReport(view, List.of(
            new Movement(7, initial.name(), initial.type(), start, start.plusMinutes(10)),
            new Movement(7, pending.name(), pending.type(), start.plusMinutes(10), start.plusMinutes(30)),
            new Movement(7, finalColumn.name(), finalColumn.type(), start.plusMinutes(30), null)), start.plusHours(3));
        String output = Reports.timeReport(report);
        assertTrue(output.contains("Tempo para concluir: 0d 00h 30m 00.000s"));
        assertTrue(output.contains("duração: 0d 00h 10m 00.000s"));
        assertTrue(output.contains("duração: 0d 00h 20m 00.000s"));
        assertTrue(output.contains("Concluídos: 1 de 1"));
    }
    @Test void blockReportSumsClosedAndOpenBlocks() {
        Board board = new Board(5, "Projeto", start);
        var report = new BlockReport(board, List.of(
            new Block(7, "API", start, "Falta token", start.plusMinutes(5), "Token liberado"),
            new Block(7, "API", start.plusMinutes(10), "Aguardando revisão", null, null)), start.plusMinutes(30));
        String output = Reports.blockReport(report);
        assertTrue(output.contains("Falta token"));
        assertTrue(output.contains("Token liberado"));
        assertTrue(output.contains("ainda bloqueado"));
        assertTrue(output.contains("#7 API: 0d 00h 25m 00.000s"));
    }
    @Test void durationsOverOneDay() {
        assertEquals("1d 01h 01m 01.250s", Reports.duration(Duration.ofHours(25).plusMinutes(1).plusSeconds(1).plusMillis(250)));
    }
}
