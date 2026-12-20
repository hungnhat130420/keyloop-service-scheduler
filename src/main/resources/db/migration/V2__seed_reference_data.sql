-- Demo reference data. In a real system this would come from dealership master-data services.

INSERT INTO dealership (id, name, time_zone, open_time, close_time) VALUES
    (1, 'Downtown Motors', 'Asia/Ho_Chi_Minh', '08:00:00', '18:00:00'),
    (2, 'Riverside Auto',  'Asia/Ho_Chi_Minh', '08:00:00', '17:00:00');

INSERT INTO service_type (id, code, name, duration_minutes) VALUES
    (1, 'OIL_CHANGE',       'Oil change',            60),
    (2, 'BRAKE_SERVICE',    'Brake service',        120),
    (3, 'FULL_INSPECTION',  'Full inspection',      180),
    (4, 'EV_BATTERY_CHECK', 'EV battery check',      90);

-- Downtown Motors: 3 technicians, 2 bays. Riverside Auto: 1 technician, 1 bay.
INSERT INTO technician (id, dealership_id, full_name, active) VALUES
    (1, 1, 'Minh Tran',   TRUE),
    (2, 1, 'Lan Nguyen',  TRUE),
    (3, 1, 'Tuan Le',     TRUE),
    (4, 2, 'An Pham',     TRUE);

-- Nobody is qualified for EV_BATTERY_CHECK yet.
INSERT INTO technician_skill (technician_id, service_type_id) VALUES
    (1, 1), (1, 2),          -- Minh: oil change, brakes
    (2, 1), (2, 3),          -- Lan: oil change, full inspection
    (3, 2),                  -- Tuan: brakes
    (4, 1), (4, 2), (4, 3);  -- An: oil change, brakes, full inspection

INSERT INTO service_bay (id, dealership_id, name, active) VALUES
    (1, 1, 'Bay A', TRUE),
    (2, 1, 'Bay B', TRUE),
    (3, 2, 'Bay 1', TRUE);

INSERT INTO customer (id, full_name, email, phone) VALUES
    (1, 'Nguyen Van A', 'van.a@example.com', '+84900000001'),
    (2, 'Tran Thi B',   'thi.b@example.com', '+84900000002');

INSERT INTO vehicle (id, customer_id, vin, make, model, model_year) VALUES
    (1, 1, '1HGCM82633A004352', 'Honda',  'Civic',   2021),
    (2, 1, 'JTDKB20U793456789', 'Toyota', 'Corolla', 2019),
    (3, 2, 'WVWZZZ1KZAW123456', 'Volkswagen', 'Golf', 2022);

-- Move identity counters past the explicit ids above.
ALTER TABLE dealership   ALTER COLUMN id RESTART WITH 100;
ALTER TABLE service_type ALTER COLUMN id RESTART WITH 100;
ALTER TABLE technician   ALTER COLUMN id RESTART WITH 100;
ALTER TABLE service_bay  ALTER COLUMN id RESTART WITH 100;
ALTER TABLE customer     ALTER COLUMN id RESTART WITH 100;
ALTER TABLE vehicle      ALTER COLUMN id RESTART WITH 100;
