-- Round 13 (brief PART 2 U-c, ADR 0045): freighters. An aircraft is a passenger aircraft (cabin_units > 0) or a
-- freighter (cargo_tonnes > 0), never both and never neither. Existing models and aircraft keep cargo_tonnes 0.
ALTER TABLE aircraft_model ADD COLUMN cargo_tonnes INT NOT NULL DEFAULT 0;
ALTER TABLE aircraft ADD COLUMN cargo_tonnes INT NOT NULL DEFAULT 0;

-- The cabin_units > 0 checks of V1 (aircraft) and V2 (aircraft_model) have no name: drop them by what they say.
DO $$
DECLARE
    c RECORD;
    dropped INT := 0;
BEGIN
    FOR c IN
        SELECT conname, conrelid::regclass AS tab
        FROM pg_constraint
        WHERE conrelid IN ('aircraft'::regclass, 'aircraft_model'::regclass)
          AND contype = 'c'
          AND pg_get_constraintdef(oid) = 'CHECK ((cabin_units > 0))'
    LOOP
        EXECUTE format('ALTER TABLE %s DROP CONSTRAINT %I', c.tab, c.conname);
        dropped := dropped + 1;
    END LOOP;
    IF dropped <> 2 THEN
        RAISE EXCEPTION 'expected two cabin_units checks, found %', dropped;
    END IF;
END $$;

ALTER TABLE aircraft_model
    ADD CONSTRAINT ck_aircraft_model_cabin_units CHECK (cabin_units >= 0),
    ADD CONSTRAINT ck_aircraft_model_cargo_tonnes CHECK (cargo_tonnes >= 0),
    ADD CONSTRAINT ck_aircraft_model_passenger_or_freighter CHECK ((cabin_units > 0) <> (cargo_tonnes > 0));
ALTER TABLE aircraft
    ADD CONSTRAINT ck_aircraft_cabin_units CHECK (cabin_units >= 0),
    ADD CONSTRAINT ck_aircraft_cargo_tonnes CHECK (cargo_tonnes >= 0),
    ADD CONSTRAINT ck_aircraft_passenger_or_freighter CHECK ((cabin_units > 0) <> (cargo_tonnes > 0));

-- Three freighters, each unlocked by its CRG-<modelId> research.
INSERT INTO aircraft_model (model_id, name, maker, range_km, cruise_kmh, category, cabin_units, max_business,
                            max_first, cargo_tonnes, price, check_a_cost, check_d_cost, unlock_research_id) VALUES
('KF-20',  'Kestrel 20F',        'Kestrel Aerospace', 2200, 560, 3, 0, 0, 0,  20,  1500000,  22000,  150000, 'CRG-KF-20'),
('AF-60',  'Aerolis Hauler 60',  'Aerolis',           5200, 800, 6, 0, 0, 0,  60,  4800000,  70000,  480000, 'CRG-AF-60'),
('AF-120', 'Aerolis Hauler 120', 'Aerolis',           8500, 850, 8, 0, 0, 0, 120, 11000000, 160000, 1100000, 'CRG-AF-120');
