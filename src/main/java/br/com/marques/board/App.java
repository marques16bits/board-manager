package br.com.marques.board;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

import static br.com.marques.board.Models.*;

/** Aplicação de terminal: lida com entrada/saída, delegando persistência e regras. */
public final class App {
    private final BoardRepository repository;
    private final BufferedReader input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));

    private App(BoardRepository repository) { this.repository = repository; }

    public static void main(String[] args) {
        Database database = Database.fromEnvironment();
        try {
            database.initialize();
            new App(new BoardRepository(database)).run();
        } catch (NoSuchElementException e) {
            System.out.println("\nEntrada encerrada. Até logo!");
        } catch (SQLException e) {
            System.err.println("Não foi possível iniciar o banco: " + e.getMessage());
            System.err.println("Confira se o MySQL está ativo, execute database/setup.sql e configure DB_URL, DB_USER e DB_PASSWORD.");
        } catch (IOException e) {
            System.err.println("Erro de leitura: " + e.getMessage());
        }
    }

    private void run() throws IOException {
        System.out.println("\n================================\n       BOARD MANAGER | JAVA\n================================");
        while (true) {
            System.out.print("""
                \nMENU PRINCIPAL
                1 - Criar novo board
                2 - Selecionar board
                3 - Excluir boards
                4 - Sair
                """);
            try {
                switch (read("Opção: ")) {
                    case "1" -> createBoard();
                    case "2" -> selectBoard();
                    case "3" -> deleteBoard();
                    case "4" -> { System.out.println("Até logo!"); return; }
                    default -> System.out.println("Opção inválida.");
                }
            } catch (IllegalArgumentException e) {
                System.out.println("Atenção: " + e.getMessage());
            } catch (SQLException e) {
                System.out.println("Erro no banco: " + e.getMessage());
            }
        }
    }

    private void createBoard() throws IOException, SQLException {
        String name = required("Nome do board: ", 120, "Nome do board");
        String initial = withDefault("Nome da coluna inicial [A fazer]: ", "A fazer");
        long count = number("Quantidade de colunas pendentes (0 ou mais): ", 0, Integer.MAX_VALUE - 3);
        List<String> pending = new ArrayList<>();
        for (int i = 0; i < count; i++) pending.add(required("Nome da coluna pendente " + (i + 1) + ": ", 120, "Nome da coluna"));
        String finished = withDefault("Nome da coluna final [Concluído]: ", "Concluído");
        String cancelled = withDefault("Nome da coluna de cancelamento [Cancelado]: ", "Cancelado");
        long id = repository.createBoard(name, BoardRules.layout(initial, pending, finished, cancelled));
        System.out.println("Board criado com sucesso! ID: " + id);
    }

    private boolean listBoards() throws SQLException {
        List<Board> boards = repository.listBoards();
        if (boards.isEmpty()) {
            System.out.println("Nenhum board cadastrado.");
            return false;
        }
        System.out.println("\nBOARDS DISPONÍVEIS");
        boards.forEach(b -> System.out.printf("#%d - %s (criado %s)%n", b.id(), b.name(), Reports.date(b.createdAt())));
        return true;
    }

    private void selectBoard() throws IOException, SQLException {
        if (!listBoards()) return;
        long id = number("ID do board (0 para voltar): ", 0, Long.MAX_VALUE);
        if (id != 0) boardMenu(id);
    }

    private void deleteBoard() throws IOException, SQLException {
        if (!listBoards()) return;
        long id = number("ID do board para excluir (0 para voltar): ", 0, Long.MAX_VALUE);
        if (id == 0) return;
        Board board = repository.getBoard(id).board();
        System.out.println("A exclusão de '" + board.name() + "' removerá todas as colunas, cards e históricos.");
        if (!read("Digite SIM para confirmar: ").equalsIgnoreCase("SIM")) {
            System.out.println("Exclusão cancelada.");
            return;
        }
        repository.deleteBoard(id);
        System.out.println("Board excluído.");
    }

    private void boardMenu(long boardId) throws IOException, SQLException {
        while (true) {
            printBoard(repository.getBoard(boardId));
            System.out.print("""
                \nMENU DO BOARD
                1 - Criar card
                2 - Mover card para próxima coluna
                3 - Cancelar card
                4 - Bloquear card
                5 - Desbloquear card
                6 - Relatório de tempo e movimentações
                7 - Relatório de bloqueios
                8 - Fechar board
                """);
            try {
                switch (read("Opção: ")) {
                    case "1" -> {
                        String title = required("Título: ", 160, "Título");
                        String description = required("Descrição: ", 5000, "Descrição");
                        System.out.println("Card criado! ID: " + repository.createCard(boardId, title, description));
                    }
                    case "2" -> {
                        long id = cardId();
                        repository.moveNext(boardId, id);
                        System.out.println("Card movido.");
                    }
                    case "3" -> {
                        long id = cardId();
                        repository.cancelCard(boardId, id);
                        System.out.println("Card cancelado.");
                    }
                    case "4" -> {
                        long id = cardId();
                        repository.blockCard(boardId, id, required("Motivo do bloqueio: ", 2000, "Motivo"));
                        System.out.println("Card bloqueado.");
                    }
                    case "5" -> {
                        long id = cardId();
                        repository.unblockCard(boardId, id, required("Motivo do desbloqueio: ", 2000, "Motivo"));
                        System.out.println("Card desbloqueado.");
                    }
                    case "6" -> {
                        System.out.println(Reports.timeReport(repository.timeReport(boardId)));
                        read("Pressione Enter para voltar ao board.");
                    }
                    case "7" -> {
                        System.out.println(Reports.blockReport(repository.blockReport(boardId)));
                        read("Pressione Enter para voltar ao board.");
                    }
                    case "8" -> { System.out.println("Board fechado."); return; }
                    default -> System.out.println("Opção inválida.");
                }
            } catch (IllegalArgumentException e) {
                System.out.println("Atenção: " + e.getMessage());
            } catch (SQLException e) {
                System.out.println("Erro no banco: " + e.getMessage());
            }
        }
    }

    private void printBoard(BoardView view) {
        System.out.println("\n================================\nBOARD #" + view.board().id() + " | " + view.board().name());
        for (BoardColumn column : view.columns()) {
            System.out.printf("%n%d. %s [%s]%n", column.position() + 1, column.name(), column.type().label());
            List<Card> cards = view.cards().stream().filter(c -> c.columnId() == column.id()).toList();
            if (cards.isEmpty()) System.out.println("   (vazio)");
            for (Card card : cards) {
                System.out.printf("   #%d %s%s%n      %s%n      Criado: %s%n", card.id(), card.title(),
                    card.blocked() ? " [BLOQUEADO]" : "", card.description(), Reports.date(card.createdAt()));
            }
        }
        System.out.println("================================");
    }

    private long cardId() throws IOException { return number("ID do card: ", 1, Long.MAX_VALUE); }
    private String read(String prompt) throws IOException {
        System.out.print(prompt);
        System.out.flush();
        String value = input.readLine();
        if (value == null) throw new NoSuchElementException("Fim da entrada");
        return value.strip();
    }
    private String required(String prompt, int max, String field) throws IOException {
        while (true) {
            try { return BoardRules.required(read(prompt), max, field); }
            catch (IllegalArgumentException e) { System.out.println(e.getMessage()); }
        }
    }
    private String withDefault(String prompt, String fallback) throws IOException {
        while (true) {
            String value = read(prompt);
            try { return value.isEmpty() ? fallback : BoardRules.required(value, 120, "Nome da coluna"); }
            catch (IllegalArgumentException e) { System.out.println(e.getMessage()); }
        }
    }
    private long number(String prompt, long min, long max) throws IOException {
        while (true) {
            try {
                long value = Long.parseLong(read(prompt));
                if (value >= min && value <= max) return value;
            } catch (NumberFormatException ignored) { /* repete a pergunta */ }
            System.out.println("Informe um número válido entre " + min + " e " + max + ".");
        }
    }
}
