-- Outbox: events this service must publish (same design as order-service)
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

-- Inbox: events this service has already processed (idempotent consumer)
CREATE TABLE processed_events (
                                  event_id      VARCHAR(36)  NOT NULL,
                                  event_type    VARCHAR(50)  NOT NULL,
                                  processed_at  DATETIME(6)  NOT NULL,

                                  PRIMARY KEY (event_id)
);