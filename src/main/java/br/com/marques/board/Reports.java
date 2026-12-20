package br.com.marques.board;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

import static br.com.marques.board.Models.*;

/** Relatórios calculados a partir do histórico persistido, incluindo registros em aberto. */
public final class Reports {
    private Reports() {}
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss.SSS");

    public static String date(LocalDateTime utc) {
        if (utc == null) return "—";
        return utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(ZoneId.systemDefault()).format(DATE);
    }

    public static Duration elapsed(LocalDateTime start, LocalDateTime end) {
        return Duration.between(start, end);
    }

    public static String duration(Duration d) {
        if (d.isNegative()) throw new IllegalArgumentException("A duração não pode ser negativa.");
        return "%dd %02dh %02dm %02d.%03ds".formatted(d.toDays(), d.toHoursPart(), d.toMinutesPart(),
            d.toSecondsPart(), d.toMillisPart());
    }

    public static String timeReport(TimeReport report) {
        StringBuilder out = new StringBuilder();
        out.append("\n=== RELATÓRIO DE TEMPO: ").append(report.view().board().name()).append(" ===\n")
            .append("Referência: ").append(date(report.now())).append(" (horário local)\n")
            .append("Tempo corrido, inclusive durante bloqueios. Etapas terminais encerram a contagem.\n");
        if (report.view().cards().isEmpty()) return out.append("Nenhum card cadastrado.\n").toString();
        var byCard = report.movements().stream().collect(Collectors.groupingBy(Movement::cardId));
        int finished = 0;
        for (Card card : report.view().cards()) {
            var movements = byCard.getOrDefault(card.id(), java.util.List.of());
            var terminal = movements.stream().filter(m -> m.type().terminal()).findFirst();
            LocalDateTime end = terminal.map(Movement::enteredAt).orElse(report.now());
            ColumnType status = terminal.map(Movement::type).orElse(ColumnType.PENDING);
            String statusLabel = switch (status) {
                case FINAL -> "CONCLUÍDO";
                case CANCELLED -> "CANCELADO";
                default -> card.blocked() ? "EM ANDAMENTO / BLOQUEADO" : "EM ANDAMENTO";
            };
            if (status == ColumnType.FINAL) finished++;
            out.append("\n#").append(card.id()).append(" ").append(card.title()).append(" | ").append(statusLabel).append('\n');
            out.append("Criado: ").append(date(card.createdAt())).append('\n');
            String totalLabel = status == ColumnType.FINAL ? "Tempo para concluir: " :
                status == ColumnType.CANCELLED ? "Tempo até cancelamento: " : "Tempo até agora: ";
            out.append(totalLabel).append(duration(elapsed(card.createdAt(), end))).append('\n');
            for (Movement m : movements) {
                out.append("  - ").append(m.columnName()).append(" | entrada: ").append(date(m.enteredAt()));
                if (m.type().terminal()) {
                    out.append(" | etapa terminal (não acumula tempo)\n");
                } else {
                    LocalDateTime stepEnd = m.exitedAt() == null ? report.now() : m.exitedAt();
                    out.append(" | saída: ").append(m.exitedAt() == null ? "em andamento" : date(m.exitedAt()))
                        .append(" | duração: ").append(duration(elapsed(m.enteredAt(), stepEnd))).append('\n');
                }
            }
        }
        out.append("\nConcluídos: ").append(finished).append(" de ").append(report.view().cards().size()).append(" cards.\n");
        return out.toString();
    }

    public static String blockReport(BlockReport report) {
        StringBuilder out = new StringBuilder();
        out.append("\n=== RELATÓRIO DE BLOQUEIOS: ").append(report.board().name()).append(" ===\n")
            .append("Referência: ").append(date(report.now())).append(" (horário local)\n");
        if (report.blocks().isEmpty()) return out.append("Nenhum bloqueio registrado.\n").toString();
        Map<Long, Duration> totals = new LinkedHashMap<>();
        Map<Long, String> titles = new LinkedHashMap<>();
        for (Block block : report.blocks()) {
            boolean open = block.unblockedAt() == null;
            Duration time = elapsed(block.blockedAt(), open ? report.now() : block.unblockedAt());
            totals.merge(block.cardId(), time, Duration::plus);
            titles.put(block.cardId(), block.title());
            out.append("\n#").append(block.cardId()).append(" ").append(block.title()).append(open ? " | ATIVO\n" : " | ENCERRADO\n")
                .append("Bloqueado em: ").append(date(block.blockedAt())).append('\n')
                .append("Motivo: ").append(block.blockReason()).append('\n')
                .append("Desbloqueado em: ").append(open ? "ainda bloqueado" : date(block.unblockedAt())).append('\n')
                .append("Justificativa do desbloqueio: ").append(open ? "pendente" : block.unblockReason()).append('\n')
                .append("Duração: ").append(duration(time)).append('\n');
        }
        out.append("\nTOTAL POR CARD (inclui bloqueios ativos):\n");
        totals.forEach((id, total) -> out.append("#").append(id).append(" ").append(titles.get(id))
            .append(": ").append(duration(total)).append('\n'));
        return out.toString();
    }
}
