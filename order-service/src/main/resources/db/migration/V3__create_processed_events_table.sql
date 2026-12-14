CREATE TABLE processed_events (
                                  event_id      VARCHAR(36)  NOT NULL,
                                  event_type    VARCHAR(50)  NOT NULL,
                                  processed_at  DATETIME(6)  NOT NULL,

                                  PRIMARY KEY (event_id)
);