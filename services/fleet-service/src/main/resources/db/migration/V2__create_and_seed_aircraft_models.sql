-- Aircraft catalogue of the game (ADR 0011): reference data, read-only, no events. Fictional
-- makers and models with our own names and numbers. Change prices or add models with a new
-- migration, never by editing this one. Aircraft already bought keep their snapshot.
CREATE TABLE aircraft_model (
    model_id      VARCHAR(10)   PRIMARY KEY CHECK (model_id ~ '^[A-Z]{2,4}-[0-9]{2,4}$'),
    name          VARCHAR(100)  NOT NULL,
    maker         VARCHAR(100)  NOT NULL,
    range_km      INT           NOT NULL CHECK (range_km > 0),
    cruise_kmh    INT           NOT NULL CHECK (cruise_kmh > 0),
    category      SMALLINT      NOT NULL CHECK (category BETWEEN 1 AND 10),  -- lowest runway category it can use
    cabin_units   INT           NOT NULL CHECK (cabin_units > 0),            -- Economy 1, Business 2, First 3
    max_business  INT           NOT NULL CHECK (max_business >= 0),
    max_first     INT           NOT NULL CHECK (max_first >= 0),
    price         BIGINT        NOT NULL CHECK (price > 0),                  -- whole CASH units
    check_a_cost  BIGINT        NOT NULL CHECK (check_a_cost > 0),
    check_d_cost  BIGINT        NOT NULL CHECK (check_d_cost > 0)
);

INSERT INTO aircraft_model (model_id, name, maker, range_km, cruise_kmh, category, cabin_units, max_business,
                            max_first, price, check_a_cost, check_d_cost) VALUES
-- Short haul (turboprops and regional jets)
('KS-40',  'Kestrel 40',          'Kestrel Aerospace',   1600, 520,  3,  48,   8,  0,  1200000,  18000,  120000),
('KS-70',  'Kestrel 70',          'Kestrel Aerospace',   2200, 560,  4,  76,  12,  0,  1450000,  22000,  145000),
('AL-100', 'Aerolis Swift 100',   'Aerolis',             3000, 780,  5, 104,  16,  0,  2400000,  36000,  240000),
('AL-140', 'Aerolis Swift 140',   'Aerolis',             3600, 820,  6, 140,  24,  8,  3600000,  54000,  360000),
-- Medium haul (narrow bodies)
('MR-170', 'Meridian M170',       'Meridian Aeroworks',  5600, 830,  6, 180,  30, 12,  4800000,  72000,  480000),
('MR-200', 'Meridian M200',       'Meridian Aeroworks',  6400, 840,  7, 210,  36, 12,  5900000,  88000,  590000),
('NS-230', 'Norrsky Fjord 230',   'Norrsky Aviation',    7400, 850,  7, 240,  40, 16,  7200000, 108000,  720000),
-- Long haul (wide bodies)
('NS-260', 'Norrsky Fjord 260',   'Norrsky Aviation',    9800, 860,  8, 280,  48, 20,  9500000, 142000,  950000),
('MR-300', 'Meridian M300',       'Meridian Aeroworks', 11500, 880,  8, 330,  60, 24, 13000000, 195000, 1300000),
('AL-330', 'Aerolis Horizon 330', 'Aerolis',           13500, 900,  9, 380,  70, 28, 16500000, 247000, 1650000),
('NS-400', 'Norrsky Aurora 400',  'Norrsky Aviation',   14800, 900,  9, 440,  80, 32, 21000000, 315000, 2100000),
('MR-500', 'Meridian M500',       'Meridian Aeroworks', 15500, 910, 10, 560, 100, 40, 29000000, 435000, 2900000);
