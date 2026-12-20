CREATE TABLE IF NOT EXISTS boards (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    created_at DATETIME(6) NOT NULL
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS board_columns (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    board_id BIGINT NOT NULL,
    name VARCHAR(120) NOT NULL,
    position_no INT NOT NULL,
    column_type ENUM('INITIAL','PENDING','FINAL','CANCELLED') NOT NULL,
    singleton_type VARCHAR(12) GENERATED ALWAYS AS
        (CASE WHEN column_type = 'PENDING' THEN NULL ELSE column_type END) STORED,
    UNIQUE KEY uq_column_order (board_id, position_no),
    UNIQUE KEY uq_column_type (board_id, singleton_type),
    UNIQUE KEY uq_board_column (board_id, id),
    CONSTRAINT fk_columns_board FOREIGN KEY (board_id) REFERENCES boards(id),
    CONSTRAINT chk_column_position CHECK (position_no >= 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS cards (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    board_id BIGINT NOT NULL,
    column_id BIGINT NOT NULL,
    title VARCHAR(160) NOT NULL,
    description TEXT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    blocked BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_cards_column FOREIGN KEY (board_id, column_id)
        REFERENCES board_columns(board_id, id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS card_movements (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    card_id BIGINT NOT NULL,
    column_id BIGINT NOT NULL,
    entered_at DATETIME(6) NOT NULL,
    exited_at DATETIME(6) NULL,
    open_card_id BIGINT GENERATED ALWAYS AS
        (CASE WHEN exited_at IS NULL THEN card_id ELSE NULL END) STORED,
    UNIQUE KEY uq_open_movement (open_card_id),
    KEY ix_movement_card (card_id, id),
    CONSTRAINT fk_movement_card FOREIGN KEY (card_id) REFERENCES cards(id),
    CONSTRAINT fk_movement_column FOREIGN KEY (column_id) REFERENCES board_columns(id),
    CONSTRAINT chk_movement_time CHECK (exited_at IS NULL OR exited_at >= entered_at)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS card_blocks (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    card_id BIGINT NOT NULL,
    blocked_at DATETIME(6) NOT NULL,
    block_reason TEXT NOT NULL,
    unblocked_at DATETIME(6) NULL,
    unblock_reason TEXT NULL,
    open_card_id BIGINT GENERATED ALWAYS AS
        (CASE WHEN unblocked_at IS NULL THEN card_id ELSE NULL END) STORED,
    UNIQUE KEY uq_open_block (open_card_id),
    KEY ix_block_card (card_id, id),
    CONSTRAINT fk_block_card FOREIGN KEY (card_id) REFERENCES cards(id),
    CONSTRAINT chk_block_end CHECK (
        (unblocked_at IS NULL AND unblock_reason IS NULL) OR
        (unblocked_at IS NOT NULL AND unblock_reason IS NOT NULL AND unblocked_at >= blocked_at)
    )
) ENGINE=InnoDB;
