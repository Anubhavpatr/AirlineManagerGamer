-- Round 13 (brief PART 2 U-a and U-b, ADR 0045): the cargo track and the staff perk items.
-- Reference data only: no player row is touched, existing progress stays as it is.
--
-- second_effect_ref: the ref of a second effect of the same kind (a cargo service item unlocks both the BUDGET and
-- the PREMIUM side). No column is widened: CRG-SVC-NIGHT_FREIGHTER_SLOTS and its refs fit VARCHAR(40).
ALTER TABLE research_item ADD COLUMN second_effect_ref VARCHAR(40);
ALTER TABLE research_item ADD CONSTRAINT ck_research_item_second_effect
    CHECK (second_effect_ref IS NULL OR (effect_ref IS NOT NULL AND effect_ref <> second_effect_ref));

-- track gains CARGO, whose items reuse the kinds AIRCRAFT (freighters) and SERVICE (cargo services); kind gains
-- STAFF (GENERAL track; does not count toward the level rule and is not a prerequisite of any bonus, like FLEET).
-- "Exactly the aircraft track has aircraft items" and the same rule for services become implications. The V1 rule
-- was unnamed: it is found by its definition.
DO $$
DECLARE
    c RECORD;
    dropped INT := 0;
BEGIN
    FOR c IN SELECT conname FROM pg_constraint
             WHERE conrelid = 'research_item'::regclass AND contype = 'c'
               AND pg_get_constraintdef(oid) LIKE '%track%AIRCRAFT%=%kind%AIRCRAFT%'
               AND conname NOT LIKE 'ck\_%'
    LOOP
        EXECUTE format('ALTER TABLE research_item DROP CONSTRAINT %I', c.conname);
        dropped := dropped + 1;
    END LOOP;
    IF dropped <> 1 THEN
        RAISE EXCEPTION 'expected one aircraft track check on research_item, found %', dropped;
    END IF;
END $$;
ALTER TABLE research_item DROP CONSTRAINT ck_research_item_track;
ALTER TABLE research_item DROP CONSTRAINT ck_research_item_kind;
ALTER TABLE research_item DROP CONSTRAINT ck_research_item_services_kind;
ALTER TABLE research_item ADD CONSTRAINT ck_research_item_track
    CHECK (track IN ('GENERAL', 'AIRCRAFT', 'SERVICES', 'CARGO'));
ALTER TABLE research_item ADD CONSTRAINT ck_research_item_kind
    CHECK (kind IN ('BANK', 'LAB', 'TEAM', 'OFFICE', 'CARGO', 'BONUS', 'AIRCRAFT', 'SERVICE', 'FLEET', 'STAFF'));
ALTER TABLE research_item ADD CONSTRAINT ck_research_item_track_kinds CHECK (
    CASE track
        WHEN 'AIRCRAFT' THEN kind = 'AIRCRAFT'
        WHEN 'SERVICES' THEN kind = 'SERVICE'
        WHEN 'CARGO' THEN kind IN ('AIRCRAFT', 'SERVICE')
        ELSE kind NOT IN ('AIRCRAFT', 'SERVICE')
    END);
ALTER TABLE research_item ADD CONSTRAINT ck_research_item_staff_general
    CHECK (kind <> 'STAFF' OR track = 'GENERAL');

-- Freighters (costs ours): each needs the cargo option and the previous freighter.
INSERT INTO research_item (research_id, track, level, kind, name, cost, duration_seconds, general_level, general_count,
                           effect_kind, effect_ref, effect_value, sort_order) VALUES
('CRG-KF-20',  'CARGO', 1, 'AIRCRAFT', 'Kestrel 20F',        500000,  600,  NULL, NULL, 'AIRCRAFT_UNLOCK', 'KF-20',  NULL, 801),
('CRG-AF-60',  'CARGO', 1, 'AIRCRAFT', 'Aerolis Hauler 60',  1500000, 1800, NULL, NULL, 'AIRCRAFT_UNLOCK', 'AF-60',  NULL, 802),
('CRG-AF-120', 'CARGO', 1, 'AIRCRAFT', 'Aerolis Hauler 120', 4000000, 3600, NULL, NULL, 'AIRCRAFT_UNLOCK', 'AF-120', NULL, 803);

-- Cargo services: one item unlocks both sides.
INSERT INTO research_item (research_id, track, level, kind, name, cost, duration_seconds, general_level, general_count,
                           effect_kind, effect_ref, effect_value, sort_order) VALUES
('CRG-SVC-PRIORITY_RAMP',         'CARGO', 1, 'SERVICE', 'Priority ramp handling', 600000, 900, NULL, NULL, 'CARGO_SERVICE_UNLOCK', 'PRIORITY_RAMP:BUDGET',         NULL, 804),
('CRG-SVC-COLD_CHAIN',            'CARGO', 1, 'SERVICE', 'Cold chain',             600000, 900, NULL, NULL, 'CARGO_SERVICE_UNLOCK', 'COLD_CHAIN:BUDGET',            NULL, 805),
('CRG-SVC-BONDED_WAREHOUSE',      'CARGO', 1, 'SERVICE', 'Bonded warehouse',       600000, 900, NULL, NULL, 'CARGO_SERVICE_UNLOCK', 'BONDED_WAREHOUSE:BUDGET',      NULL, 806),
('CRG-SVC-BROKER_NETWORK',        'CARGO', 1, 'SERVICE', 'Broker network',         600000, 900, NULL, NULL, 'CARGO_SERVICE_UNLOCK', 'BROKER_NETWORK:BUDGET',        NULL, 807),
('CRG-SVC-RATE_DESK',             'CARGO', 1, 'SERVICE', 'Rate desk',              600000, 900, NULL, NULL, 'CARGO_SERVICE_UNLOCK', 'RATE_DESK:BUDGET',             NULL, 808),
('CRG-SVC-NIGHT_FREIGHTER_SLOTS', 'CARGO', 1, 'SERVICE', 'Night freighter slots',  600000, 900, NULL, NULL, 'CARGO_SERVICE_UNLOCK', 'NIGHT_FREIGHTER_SLOTS:BUDGET', NULL, 809);
UPDATE research_item SET second_effect_ref = replace(effect_ref, ':BUDGET', ':PREMIUM')
 WHERE effect_kind = 'CARGO_SERVICE_UNLOCK';

-- Staff perks (effects and numbers ours): totals, each item needs the previous one and the rule of its level.
INSERT INTO research_item (research_id, track, level, kind, name, cost, duration_seconds, general_level, general_count,
                           effect_kind, effect_ref, effect_value, sort_order) VALUES
('GEN-STAFF-1', 'GENERAL', 1, 'STAFF', 'Staff recruitment',  500000,  600,  NULL, NULL, 'HIRING_DISCOUNT_PERCENT',   NULL, 20, 107),
('GEN-STAFF-2', 'GENERAL', 2, 'STAFF', 'Staff academy',      1500000, 1800, 1, 3, 'TRAINING_DISCOUNT_PERCENT', NULL, 25, 207),
('GEN-STAFF-3', 'GENERAL', 3, 'STAFF', 'Senior management',  4000000, 3600, 2, 3, 'MANAGER_COVER_BONUS',       NULL, 10, 307);

INSERT INTO research_prerequisite (research_id, prerequisite_id) VALUES
('CRG-KF-20', 'GEN-CARGO-1'), ('CRG-AF-60', 'GEN-CARGO-1'), ('CRG-AF-120', 'GEN-CARGO-1'),
('CRG-AF-60', 'CRG-KF-20'), ('CRG-AF-120', 'CRG-AF-60'),
('CRG-SVC-PRIORITY_RAMP', 'GEN-CARGO-1'),
('CRG-SVC-COLD_CHAIN', 'GEN-CARGO-1'),
('CRG-SVC-BONDED_WAREHOUSE', 'GEN-CARGO-1'),
('CRG-SVC-BROKER_NETWORK', 'GEN-CARGO-1'),
('CRG-SVC-RATE_DESK', 'GEN-CARGO-1'),
('CRG-SVC-NIGHT_FREIGHTER_SLOTS', 'GEN-CARGO-1'),
('GEN-STAFF-2', 'GEN-STAFF-1'), ('GEN-STAFF-3', 'GEN-STAFF-2');
