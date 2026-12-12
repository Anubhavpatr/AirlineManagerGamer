-- Cash-flow history (docs/adr/0025-wallet-cash-flow.md): one player's movements in one currency,
-- newest first, keyset-paginated by (occurred_at, request_id). request_id is the tie-breaker that
-- makes the order total. The V2 index (player_id, occurred_at) stays: dropping it is not needed.
-- Plain CREATE INDEX: Flyway runs this in a transaction, and the table is small this round.
CREATE INDEX ix_wallet_request_history
    ON wallet_request (player_id, currency, occurred_at DESC, request_id DESC);
