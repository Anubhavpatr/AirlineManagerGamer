-- Routes start at a hub and carry a discount (docs/adr/0015-network-hubs-audits-and-pricing.md).
-- Nullable so the previous app version can still insert during a rolling deploy (expand step).
ALTER TABLE route ADD COLUMN hub_id UUID REFERENCES hub (hub_id);
ALTER TABLE route ADD COLUMN gross_cost BIGINT CHECK (gross_cost >= 0);
ALTER TABLE route ADD COLUMN discount_percent INT CHECK (discount_percent BETWEEN 0 AND 100);
ALTER TABLE route ADD CONSTRAINT ck_route_cost_within_gross CHECK (gross_cost IS NULL OR opening_cost <= gross_cost);

-- Routes requested before hubs: no hub (not backfilled), charged the gross price with no discount.
UPDATE route SET gross_cost = opening_cost, discount_percent = 0 WHERE gross_cost IS NULL;

-- Routes opened at a hub (its discount) and a hub's active routes.
CREATE INDEX ix_route_hub ON route (hub_id, status) WHERE hub_id IS NOT NULL;
