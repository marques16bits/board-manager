package br.com.marques.board;

import java.util.ArrayList;
import java.util.List;

import static br.com.marques.board.Models.*;

/** Regras de negócio independentes de SQL e da interface de terminal. */
public final class BoardRules {
    private BoardRules() {}

    public static String required(String value, int max, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " é obrigatório(a).");
        }
        String clean = value.strip();
        if (clean.codePointCount(0, clean.length()) > max) {
            throw new IllegalArgumentException(field + " deve ter até " + max + " caracteres.");
        }
        return clean;
    }

    public static List<ColumnSpec> layout(String initial, List<String> pending,
                                          String finished, String cancelled) {
        var columns = new ArrayList<ColumnSpec>();
        columns.add(new ColumnSpec(required(initial, 120, "Nome da coluna"), ColumnType.INITIAL));
        for (String name : pending) {
            columns.add(new ColumnSpec(required(name, 120, "Nome da coluna"), ColumnType.PENDING));
        }
        columns.add(new ColumnSpec(required(finished, 120, "Nome da coluna"), ColumnType.FINAL));
        columns.add(new ColumnSpec(required(cancelled, 120, "Nome da coluna"), ColumnType.CANCELLED));
        return List.copyOf(columns);
    }

    public static void validateLayout(List<ColumnSpec> columns) {
        if (columns == null || columns.size() < 3) {
            throw new IllegalArgumentException("O board precisa de pelo menos três colunas.");
        }
        int last = columns.size() - 1;
        for (int i = 0; i <= last; i++) {
            ColumnSpec column = columns.get(i);
            required(column.name(), 120, "Nome da coluna");
            ColumnType expected = i == 0 ? ColumnType.INITIAL :
                i == last - 1 ? ColumnType.FINAL : i == last ? ColumnType.CANCELLED : ColumnType.PENDING;
            if (column.type() != expected) {
                throw new IllegalArgumentException("Ordem inválida: inicial, pendentes, final, cancelamento.");
            }
        }
    }

    public static BoardColumn destination(List<BoardColumn> columns, Card card, boolean cancel) {
        BoardColumn current = columns.stream().filter(c -> c.id() == card.columnId()).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Coluna atual inválida."));
        if (card.blocked()) throw new IllegalArgumentException("Desbloqueie o card antes de movê-lo.");
        if (current.type().terminal()) throw new IllegalArgumentException("O card já foi concluído ou cancelado.");
        return columns.stream().filter(c -> cancel ? c.type() == ColumnType.CANCELLED
                : c.position() == current.position() + 1 && c.type() != ColumnType.CANCELLED)
            .findFirst().orElseThrow(() -> new IllegalArgumentException("Não existe uma próxima coluna válida."));
    }

    public static void validateBlock(Card card, BoardColumn column, String reason) {
        required(reason, 2000, "Motivo do bloqueio");
        if (column.type().terminal()) throw new IllegalArgumentException("Não é possível bloquear um card encerrado.");
        if (card.blocked()) throw new IllegalArgumentException("O card já está bloqueado.");
    }

    public static void validateUnblock(Card card, String reason) {
        required(reason, 2000, "Motivo do desbloqueio");
        if (!card.blocked()) throw new IllegalArgumentException("O card não está bloqueado.");
    }
}
