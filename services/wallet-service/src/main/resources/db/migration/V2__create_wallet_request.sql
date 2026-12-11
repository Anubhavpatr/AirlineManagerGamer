-- Credit and debit requests (docs/adr/0006-wallet-credit-debit.md).
-- The answer given to each request, by the asker's request id: a request repeated with the same
-- id is not applied again and gets the same answer. Written once, never updated.
CREATE TABLE wallet_request (
    request_id      UUID          PRIMARY KEY,
    event_id        UUID          NOT NULL,                       -- event id of the first answer
    player_id       UUID          NOT NULL REFERENCES wallet (player_id),
    outcome         VARCHAR(30)   NOT NULL CHECK (outcome IN ('CREDITED', 'DEBITED', 'DEBIT_REJECTED')),
    currency        VARCHAR(30)   NOT NULL CHECK (currency IN ('CASH', 'CREDITS', 'PRESTIGE', 'RESEARCH_POINTS')),
    amount          BIGINT        NOT NULL CHECK (amount > 0),
    reason          VARCHAR(100)  NOT NULL,
    balances        JSONB         NOT NULL,                       -- every currency after the request
    rejection_code  VARCHAR(100),                                 -- only for DEBIT_REJECTED
    occurred_at     TIMESTAMPTZ   NOT NULL,
    CHECK ((outcome = 'DEBIT_REJECTED') = (rejection_code IS NOT NULL))
);

-- A player's money history in time order.
CREATE INDEX ix_wallet_request_player ON wallet_request (player_id, occurred_at);
