CREATE TABLE outbox_events (
                               id            BIGINT         NOT NULL AUTO_INCREMENT,
                               event_id      VARCHAR(36)    NOT NULL,
                               aggregate_id  BIGINT         NOT NULL,           -- the orderId
                               event_type    VARCHAR(50)    NOT NULL,
                               topic         VARCHAR(100)   NOT NULL,
                               message_key   VARCHAR(100)   NOT NULL,
                               payload       VARCHAR(4000)  NOT NULL,           -- the event as JSON text
                               created_at    DATETIME(6)    NOT NULL,
                               published_at  DATETIME(6)    NULL,               -- NULL = not sent yet

                               PRIMARY KEY (id),
                               CONSTRAINT uk_outbox_event_id UNIQUE (event_id),
                               INDEX idx_outbox_unpublished (published_at, id)
);