-- Round 11 (brief PART 1 S-c and PART 2 F-a, ADR 0038): the services track and the fleet purchasing items.
-- Reference data only: no player row is touched, existing progress stays as it is.
--
-- track gains SERVICES; kind gains SERVICE (the services track, exactly) and FLEET (GENERAL track; does not
-- count toward the level rule and is not a prerequisite of any bonus, like BONUS). The V1 column CHECKs
-- were unnamed, so PostgreSQL named them research_item_track_check and research_item_kind_check.
ALTER TABLE research_item DROP CONSTRAINT research_item_track_check;
ALTER TABLE research_item DROP CONSTRAINT research_item_kind_check;
ALTER TABLE research_item ADD CONSTRAINT ck_research_item_track
    CHECK (track IN ('GENERAL', 'AIRCRAFT', 'SERVICES'));
ALTER TABLE research_item ADD CONSTRAINT ck_research_item_kind
    CHECK (kind IN ('BANK', 'LAB', 'TEAM', 'OFFICE', 'CARGO', 'BONUS', 'AIRCRAFT', 'SERVICE', 'FLEET'));
ALTER TABLE research_item ADD CONSTRAINT ck_research_item_services_kind
    CHECK ((track = 'SERVICES') = (kind = 'SERVICE'));
ALTER TABLE research_item ADD CONSTRAINT ck_research_item_fleet_general
    CHECK (kind <> 'FLEET' OR track = 'GENERAL');

-- Services track (names ours). Per service two items: PREMIUM unlocks +2, BUDGET unlocks -2 (effect
-- SERVICE_UNLOCK, ref <SERVICE_ID>:<SIDE>, no value). Level 1: the GROUND and CABIN services, general level 1
-- with 2 items done, 400,000 R$, 600 s. Level 2: the PARTNERS services, general level 2 with 2 items done,
-- 1,200,000 R$, 1,800 s. No bonus item in round 11.
-- (research_id, track, level, kind, name, cost, duration_seconds, general_level, general_count, effect_kind, effect_ref, effect_value, sort_order)
INSERT INTO research_item (research_id, track, level, kind, name, cost, duration_seconds, general_level, general_count,
                           effect_kind, effect_ref, effect_value, sort_order) VALUES
('SRV-DESKS-PREMIUM',         'SERVICES', 1, 'SERVICE', 'Desks and queues: premium',         400000,  600,  1, 2, 'SERVICE_UNLOCK', 'DESKS:PREMIUM',         NULL, 701),
('SRV-DESKS-BUDGET',          'SERVICES', 1, 'SERVICE', 'Desks and queues: budget',          400000,  600,  1, 2, 'SERVICE_UNLOCK', 'DESKS:BUDGET',          NULL, 702),
('SRV-LOUNGES-PREMIUM',       'SERVICES', 1, 'SERVICE', 'Lounges: premium',                  400000,  600,  1, 2, 'SERVICE_UNLOCK', 'LOUNGES:PREMIUM',       NULL, 703),
('SRV-LOUNGES-BUDGET',        'SERVICES', 1, 'SERVICE', 'Lounges: budget',                   400000,  600,  1, 2, 'SERVICE_UNLOCK', 'LOUNGES:BUDGET',        NULL, 704),
('SRV-BAGGAGE-PREMIUM',       'SERVICES', 1, 'SERVICE', 'Baggage handling: premium',         400000,  600,  1, 2, 'SERVICE_UNLOCK', 'BAGGAGE:PREMIUM',       NULL, 705),
('SRV-BAGGAGE-BUDGET',        'SERVICES', 1, 'SERVICE', 'Baggage handling: budget',          400000,  600,  1, 2, 'SERVICE_UNLOCK', 'BAGGAGE:BUDGET',        NULL, 706),
('SRV-GATES-PREMIUM',         'SERVICES', 1, 'SERVICE', 'Gate service: premium',             400000,  600,  1, 2, 'SERVICE_UNLOCK', 'GATES:PREMIUM',         NULL, 707),
('SRV-GATES-BUDGET',          'SERVICES', 1, 'SERVICE', 'Gate service: budget',              400000,  600,  1, 2, 'SERVICE_UNLOCK', 'GATES:BUDGET',          NULL, 708),
('SRV-SEAT_PITCH-PREMIUM',    'SERVICES', 1, 'SERVICE', 'Seat pitch: premium',               400000,  600,  1, 2, 'SERVICE_UNLOCK', 'SEAT_PITCH:PREMIUM',    NULL, 709),
('SRV-SEAT_PITCH-BUDGET',     'SERVICES', 1, 'SERVICE', 'Seat pitch: budget',                400000,  600,  1, 2, 'SERVICE_UNLOCK', 'SEAT_PITCH:BUDGET',     NULL, 710),
('SRV-CATERING-PREMIUM',      'SERVICES', 1, 'SERVICE', 'Catering: premium',                 400000,  600,  1, 2, 'SERVICE_UNLOCK', 'CATERING:PREMIUM',      NULL, 711),
('SRV-CATERING-BUDGET',       'SERVICES', 1, 'SERVICE', 'Catering: budget',                  400000,  600,  1, 2, 'SERVICE_UNLOCK', 'CATERING:BUDGET',       NULL, 712),
('SRV-ENTERTAINMENT-PREMIUM', 'SERVICES', 1, 'SERVICE', 'In-flight entertainment: premium',  400000,  600,  1, 2, 'SERVICE_UNLOCK', 'ENTERTAINMENT:PREMIUM', NULL, 713),
('SRV-ENTERTAINMENT-BUDGET',  'SERVICES', 1, 'SERVICE', 'In-flight entertainment: budget',   400000,  600,  1, 2, 'SERVICE_UNLOCK', 'ENTERTAINMENT:BUDGET',  NULL, 714),
('SRV-CREW_RATIO-PREMIUM',    'SERVICES', 1, 'SERVICE', 'Cabin crew ratio: premium',         400000,  600,  1, 2, 'SERVICE_UNLOCK', 'CREW_RATIO:PREMIUM',    NULL, 715),
('SRV-CREW_RATIO-BUDGET',     'SERVICES', 1, 'SERVICE', 'Cabin crew ratio: budget',          400000,  600,  1, 2, 'SERVICE_UNLOCK', 'CREW_RATIO:BUDGET',     NULL, 716),
('SRV-STOPOVERS-PREMIUM',     'SERVICES', 2, 'SERVICE', 'Stopover stays: premium',           1200000, 1800, 2, 2, 'SERVICE_UNLOCK', 'STOPOVERS:PREMIUM',     NULL, 717),
('SRV-STOPOVERS-BUDGET',      'SERVICES', 2, 'SERVICE', 'Stopover stays: budget',            1200000, 1800, 2, 2, 'SERVICE_UNLOCK', 'STOPOVERS:BUDGET',      NULL, 718),
('SRV-RAIL_LINKS-PREMIUM',    'SERVICES', 2, 'SERVICE', 'Rail and coach links: premium',     1200000, 1800, 2, 2, 'SERVICE_UNLOCK', 'RAIL_LINKS:PREMIUM',    NULL, 719),
('SRV-RAIL_LINKS-BUDGET',     'SERVICES', 2, 'SERVICE', 'Rail and coach links: budget',      1200000, 1800, 2, 2, 'SERVICE_UNLOCK', 'RAIL_LINKS:BUDGET',     NULL, 720),
('SRV-CLUB-PREMIUM',          'SERVICES', 2, 'SERVICE', 'Frequent-flyer club: premium',      1200000, 1800, 2, 2, 'SERVICE_UNLOCK', 'CLUB:PREMIUM',          NULL, 721),
('SRV-CLUB-BUDGET',           'SERVICES', 2, 'SERVICE', 'Frequent-flyer club: budget',       1200000, 1800, 2, 2, 'SERVICE_UNLOCK', 'CLUB:BUDGET',           NULL, 722),
('SRV-SAFETY_AUDITS-PREMIUM', 'SERVICES', 2, 'SERVICE', 'Safety audits: premium',            1200000, 1800, 2, 2, 'SERVICE_UNLOCK', 'SAFETY_AUDITS:PREMIUM', NULL, 723),
('SRV-SAFETY_AUDITS-BUDGET',  'SERVICES', 2, 'SERVICE', 'Safety audits: budget',             1200000, 1800, 2, 2, 'SERVICE_UNLOCK', 'SAFETY_AUDITS:BUDGET',  NULL, 724);

-- Fleet purchasing (PART 2 F-a): multiple-aircraft discount cap totals in basis points (the player's cap is the
-- largest total of their DONE items; fleet's base cap without any is 600). Each item needs the previous one and
-- the level rule of its level, like the other general items.
INSERT INTO research_item (research_id, track, level, kind, name, cost, duration_seconds, general_level, general_count,
                           effect_kind, effect_ref, effect_value, sort_order) VALUES
('GEN-FLEET-1', 'GENERAL', 2, 'FLEET', 'Fleet purchasing I',   800000,  900,  1, 3, 'PURCHASE_DISCOUNT_CAP_BP', NULL, 800,  206),
('GEN-FLEET-2', 'GENERAL', 3, 'FLEET', 'Fleet purchasing II',  2400000, 2700, 2, 3, 'PURCHASE_DISCOUNT_CAP_BP', NULL, 1000, 306),
('GEN-FLEET-3', 'GENERAL', 4, 'FLEET', 'Fleet purchasing III', 6000000, 7200, 3, 3, 'PURCHASE_DISCOUNT_CAP_BP', NULL, 1200, 406);

INSERT INTO research_prerequisite (research_id, prerequisite_id) VALUES
('GEN-FLEET-2', 'GEN-FLEET-1'), ('GEN-FLEET-3', 'GEN-FLEET-2');
