-- Round 7, ADR 0023: the market sizes (1..10, World's rule) of a route's two airports, looked up
-- through the World ACL before the transaction and stored when the route is requested. Published on
-- network.RouteOpened (additive fromMarketSize / toMarketSize) so Operations can size demand without
-- calling World.
-- Nullable: routes requested before round 7 have no sizes (not backfilled: Operations reads a missing
-- size as 5), an older World sends none, and the previous app version can still insert during a
-- rolling deploy (expand step).
ALTER TABLE route ADD COLUMN from_market_size INT CHECK (from_market_size BETWEEN 1 AND 10);
ALTER TABLE route ADD COLUMN to_market_size INT CHECK (to_market_size BETWEEN 1 AND 10);
