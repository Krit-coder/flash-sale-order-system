CREATE TABLE payments (
                          id              BIGINT         NOT NULL AUTO_INCREMENT,
                          payment_ref     VARCHAR(30)    NOT NULL,
                          order_id        BIGINT         NOT NULL,
                          amount          DECIMAL(12,2)  NOT NULL,
                          status          VARCHAR(20)    NOT NULL,
                          failure_reason  VARCHAR(100)   NULL,
                          created_at      DATETIME(6)    NOT NULL,

                          PRIMARY KEY (id),
                          CONSTRAINT uk_payments_ref      UNIQUE (payment_ref),
                          CONSTRAINT uk_payments_order_id UNIQUE (order_id),     -- ONE payment per order, ever
                          CONSTRAINT chk_payments_amount  CHECK (amount > 0)
);

CREATE TABLE outbox_events (
                               id            BIGINT         NOT NULL AUTO_INCREMENT,
                               event_id      VARCHAR(36)    NOT NULL,
                               aggregate_id  BIGINT         NOT NULL,
                               event_type    VARCHAR(50)    NOT NULL,
                               topic         VARCHAR(100)   NOT NULL,
                               message_key   VARCHAR(100)   NOT NULL,
                               payload       VARCHAR(4000)  NOT NULL,
                               created_at    DATETIME(6)    NOT NULL,
                               published_at  DATETIME(6)    NULL,

                               PRIMARY KEY (id),
                               CONSTRAINT uk_outbox_event_id UNIQUE (event_id),
                               INDEX idx_outbox_unpublished (published_at, id)
);

CREATE TABLE processed_events (
                                  event_id      VARCHAR(36)  NOT NULL,
                                  event_type    VARCHAR(50)  NOT NULL,
                                  processed_at  DATETIME(6)  NOT NULL,

                                  PRIMARY KEY (event_id)
);