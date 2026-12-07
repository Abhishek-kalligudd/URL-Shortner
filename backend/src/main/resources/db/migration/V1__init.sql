CREATE TABLE short_urls (
    id BIGINT NOT NULL AUTO_INCREMENT,
    short_code VARCHAR(20) NOT NULL,
    original_url VARCHAR(2048) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NULL,
    total_clicks BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT pk_short_urls PRIMARY KEY (id),
    CONSTRAINT uk_short_urls_short_code UNIQUE (short_code)
);

CREATE TABLE click_events (
    id BIGINT NOT NULL AUTO_INCREMENT,
    url_id BIGINT NOT NULL,
    clicked_at DATETIME(6) NOT NULL,
    ip_address VARCHAR(45) NULL,
    user_agent VARCHAR(512) NULL,
    referrer VARCHAR(2048) NULL,
    CONSTRAINT pk_click_events PRIMARY KEY (id),
    CONSTRAINT fk_click_events_url FOREIGN KEY (url_id) REFERENCES short_urls (id) ON DELETE CASCADE
);

CREATE INDEX idx_click_events_url_clicked ON click_events (url_id, clicked_at);
