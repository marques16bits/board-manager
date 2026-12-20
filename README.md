# Board Manager — Java + Maven + MySQL

Gerenciador de tarefas estilo Kanban no terminal. Cada board tem um fluxo próprio, com cards, histórico de movimentações e de bloqueios. O MySQL é a fonte persistente de dados.

## Pré-requisitos

- Java JDK 25 (LTS); o projeto compila e executa usando Java 25.
- Maven instalado (`mvn -v`).
- MySQL Server 8.0.16+ (recomendado MySQL 8.4) em execução e uma conta com permissão para criar e manipular tabelas no banco do projeto.
- IntelliJ IDEA (opcional, também funciona no terminal).

## 1. Configurar o MySQL

Crie o banco uma única vez. Pelo MySQL Workbench, abra e execute o arquivo `database/setup.sql`. Pelo terminal (se o cliente `mysql` estiver no PATH), execute na raiz deste projeto:

```bash
mysql -u root -p < database/setup.sql
```

Isso cria o banco `board_db`. Na primeira execução, o programa lê `src/main/resources/schema.sql` e cria as cinco tabelas com `CREATE TABLE IF NOT EXISTS`. Reiniciar o programa **não** apaga os dados.

O usuário da aplicação precisa das permissões CREATE, SELECT, INSERT, UPDATE e DELETE neste banco (incluindo permissão REFERENCES para as chaves estrangeiras). Para uso fora de desenvolvimento, utilize uma conta dedicada e conceda apenas as permissões necessárias, em vez de `root`.

## 2. Configurar a conexão e rodar no macOS

Abra o terminal na pasta que contém `pom.xml`. Exemplo, se você extrair na pasta Downloads:

```bash
cd ~/Downloads/board-manager
```

No terminal zsh, configure:

```bash
export DB_URL='jdbc:mysql://localhost:3306/board_db'
export DB_USER='root'
read -rs 'DB_PASSWORD?Senha do MySQL: '
export DB_PASSWORD
echo
```

Digite sua senha quando solicitado; os caracteres não serão exibidos. Não confunda a senha do banco MySQL com a senha do Mac. Se a sua conta não tiver senha, pressione Enter (não use conta sem senha em produção). Substitua `root` pelo seu usuário se for diferente. As variáveis valem apenas para a sessão atual; não grave senhas no código, no Git ou no `.zshrc`.

```bash
mvn clean compile exec:java
```

O Maven baixa o driver JDBC e os plugins do Maven Central na primeira execução. O menu do projeto aparecerá quando o MySQL estiver acessível.

## 3. Rodar no IntelliJ IDEA

1. Extraia o ZIP e abra, no IntelliJ, a pasta `board-manager` (ou seu `pom.xml`).
2. Importe como projeto Maven e escolha o JDK 25 em Project Structure.
3. Aguarde o Maven carregar todas as dependências.
4. Abra `src/main/java/br/com/marques/board/App.java` e crie uma configuração de execução do método `main`.
5. Em Run > Edit Configurations, configure as variáveis de ambiente `DB_URL`, `DB_USER` e `DB_PASSWORD` com os valores do seu banco. Não compartilhe essa configuração com o Git.
6. Execute `App.main()`.

Alternativamente, abra o terminal integrado do IntelliJ e use os comandos da seção anterior.

## 4. Passo a passo de uso

### Menu principal

```text
1 - Criar novo board
2 - Selecionar board
3 - Excluir boards
4 - Sair
```

Ao criar um board, informe o nome, os nomes das colunas iniciais e terminais e a quantidade de colunas pendentes que desejar (inclusive zero). Por exemplo:

```text
A fazer → Em desenvolvimento → Em revisão → Concluído → Cancelado
```

O card começa em A fazer. Ao avançar, passa por cada etapa intermediária e chega em Concluído. **Cancelado não é uma etapa de avanço**, é uma saída alternativa a partir de qualquer etapa não terminal enquanto o card não estiver bloqueado.

### Menu do board

```text
1 - Criar card
2 - Mover card para próxima coluna
3 - Cancelar card
4 - Bloquear card
5 - Desbloquear card
6 - Relatório de tempo e movimentações
7 - Relatório de bloqueios
8 - Fechar board
```

Use os IDs exibidos ao lado dos boards e cards (`#ID`, informe apenas o número). Para criar um card, forneça título e descrição. Para bloquear e desbloquear, forneça uma justificativa não vazia.

### Relatórios

- Tempo: exibe todos os cards, status, data de criação, entrada/saída de cada coluna e tempo transcorrido por etapa. Concluídos têm tempo total até a entrada na coluna final. Cancelados são identificados separadamente; em andamento acumulam até a consulta. As colunas terminais não acrescentam tempo ao cálculo. O tempo por coluna é corrido, incluindo eventuais bloqueios.
- Bloqueios: lista todos os eventos ativos e encerrados, início/fim, duração, justificativa de bloqueio e de desbloqueio, e soma acumulada por card. Bloqueios ativos são calculados até o momento da consulta.
- Os relatórios são exibidos no terminal. Os registros de horário são armazenados em UTC no banco, com precisão de microssegundos, e exibidos no fuso do sistema.

A exclusão do board pede confirmação e remove permanentemente seus cards, colunas e históricos em uma transação. Fechar board não exclui nada.

## 5. Organização do código

```text
board-manager/
├── pom.xml                 # Maven: driver MySQL, testes, compilação e execução
├── database/setup.sql      # Criação do banco
└── src/
    ├── main/
    │   ├── java/br/com/marques/board/
    │   │   ├── App.java              # Interface de terminal
    │   │   ├── Models.java           # Records e enum das entidades
    │   │   ├── BoardRules.java       # Regras de negócio
    │   │   ├── Database.java         # Configuração e esquema do banco
    │   │   ├── BoardRepository.java  # JDBC + transações
    │   │   └── Reports.java          # Cálculos e formatação dos relatórios
    │   └── resources/schema.sql
    └── test/java/br/com/marques/board/
        ├── BoardRulesTest.java       # Testes unitários JUnit
        └── MySqlIntegrationTest.java # Teste opcional com MySQL real
```

### Modelagem relacional

```mermaid
erDiagram
    BOARDS ||--|{ BOARD_COLUMNS : possui
    BOARD_COLUMNS ||--o{ CARDS : contem
    CARDS ||--|{ CARD_MOVEMENTS : registra
    BOARD_COLUMNS ||--o{ CARD_MOVEMENTS : recebe
    CARDS ||--o{ CARD_BLOCKS : registra
```

| Tabela | Responsabilidade |
| --- | --- |
| `boards` | Nome, ID e data de criação do board |
| `board_columns` | Nome, ordem, tipo e vínculo com o board |
| `cards` | Coluna atual, título, descrição, data de criação, estado bloqueado |
| `card_movements` | Histórico de entrada e saída de cada coluna |
| `card_blocks` | Histórico completo dos bloqueios e desbloqueios |

As consultas JDBC usam `PreparedStatement`. O banco reforça a unicidade da ordem e das colunas de tipos exclusivos, a integridade referencial, e garante no máximo uma movimentação e um bloqueio em aberto por card. A regra de ordenação, a quantidade mínima de colunas e as transições permitidas são verificadas na aplicação. As mudanças de coluna e estado são transacionais; um bloqueio de linha no board coordena operações concorrentes da aplicação.

## 6. Testes

```bash
mvn test
```

Os testes unitários verificam o layout, movimentos permitidos, cancelamento, bloqueio, desbloqueio e os relatórios. Um teste de integração opcional usa um MySQL real, cadastra um board com nome único, percorre seu fluxo e depois exclui apenas o board de teste.

Para habilitá-lo, crie um banco separado de teste e configure a URL dele (e a mesma conta ou outra com as permissões apropriadas):

```sql
CREATE DATABASE IF NOT EXISTS board_test CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

```bash
export BOARD_TEST_DB_URL='jdbc:mysql://localhost:3306/board_test'
mvn test
unset BOARD_TEST_DB_URL
```

Sem essa variável, o teste de integração será ignorado pelo JUnit.

## Decisões de implementação

- Java puro com JDBC e Maven, sem Spring Boot (o escopo é um aplicativo de terminal).
- Concluído e Cancelado são estados terminais: não podem avançar, ser cancelados novamente nem bloqueados.
- Um bloqueio impede inclusive o cancelamento até o desbloqueio.
- O usuário pode nomear todas as colunas e criar qualquer quantidade de pendentes. Não é oferecida edição posterior do layout, por não fazer parte do requisito.
- Títulos, descrições e justificativas são obrigatórios; limites de tamanho são validados para proteger o banco.
- Relatórios são gerados a partir dos dados persistidos; não exportam arquivos automaticamente.

## Se algo der errado

- `Access denied`: verifique o usuário e a senha do MySQL.
- `Unknown database 'board_db'`: execute `database/setup.sql` antes de iniciar.
- `Communications link failure`: confirme que o servidor está rodando e que a URL/porta estão corretas.
- `mvn: command not found`: confirme se o Maven está no PATH com `mvn -v`.
- Erro de JDK: confirme `java -version` e o Java home informado por `mvn -v`.
