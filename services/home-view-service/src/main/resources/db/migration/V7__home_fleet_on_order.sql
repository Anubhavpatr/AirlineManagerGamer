-- Round 6, ADR 0020: aircraft paid for and still travelling to the player (fleet IN_DELIVERY).
-- fleet.AircraftDeliveryScheduled +1, fleet.AircraftDelivered -1 (never below 0: aircraft paid before
-- round 6 were delivered without a schedule event). Existing rows start at 0.
ALTER TABLE home_fleet ADD COLUMN on_order INTEGER NOT NULL DEFAULT 0;
ALTER TABLE home_fleet ADD CONSTRAINT ck_home_fleet_on_order_not_negative CHECK (on_order >= 0);
