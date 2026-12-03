-- Demo master data used by the dev profile and integration demos.
-- BOM structure exercises the diamond case: TP-1300 is reachable through
-- both TP-1100 and TP-1200, so roll-up must sum the accumulated quantities.

INSERT INTO parts (part_number, name, category, description, unit, lifecycle_state, current_revision, created_by, created_at)
VALUES ('TP-1000', 'Electric Drive Unit', 'ASSEMBLY', 'Top level assembly', 'PCS', 'RELEASED', 'B', 'system', CURRENT_TIMESTAMP);
INSERT INTO parts (part_number, name, category, description, unit, lifecycle_state, current_revision, created_by, created_at)
VALUES ('TP-1100', 'Motor Controller', 'CONTROLLER', 'Three phase motor controller', 'PCS', 'RELEASED', 'B', 'system', CURRENT_TIMESTAMP);
INSERT INTO parts (part_number, name, category, description, unit, lifecycle_state, current_revision, created_by, created_at)
VALUES ('TP-1200', 'Gearbox Housing', 'HOUSING', 'Cast aluminium housing', 'PCS', 'RELEASED', 'A', 'system', CURRENT_TIMESTAMP);
INSERT INTO parts (part_number, name, category, description, unit, lifecycle_state, current_revision, created_by, created_at)
VALUES ('TP-1300', 'Bearing 6204-2RS', 'STANDARD_PART', 'Deep groove ball bearing', 'PCS', 'RELEASED', 'A', 'system', CURRENT_TIMESTAMP);
INSERT INTO parts (part_number, name, category, description, unit, lifecycle_state, current_revision, created_by, created_at)
VALUES ('TP-1400', 'Bolt M8x30', 'FASTENER', 'Hex flange bolt', 'PCS', 'RELEASED', 'A', 'system', CURRENT_TIMESTAMP);

INSERT INTO bom_lines (parent_part_id, child_part_id, quantity, unit, find_number, created_by, created_at)
SELECT p.id, c.id, 1.0000, 'PCS', 10, 'system', CURRENT_TIMESTAMP
FROM parts p, parts c WHERE p.part_number = 'TP-1000' AND c.part_number = 'TP-1100';

INSERT INTO bom_lines (parent_part_id, child_part_id, quantity, unit, find_number, created_by, created_at)
SELECT p.id, c.id, 1.0000, 'PCS', 20, 'system', CURRENT_TIMESTAMP
FROM parts p, parts c WHERE p.part_number = 'TP-1000' AND c.part_number = 'TP-1200';

INSERT INTO bom_lines (parent_part_id, child_part_id, quantity, unit, find_number, created_by, created_at)
SELECT p.id, c.id, 2.0000, 'PCS', 10, 'system', CURRENT_TIMESTAMP
FROM parts p, parts c WHERE p.part_number = 'TP-1200' AND c.part_number = 'TP-1300';

INSERT INTO bom_lines (parent_part_id, child_part_id, quantity, unit, find_number, created_by, created_at)
SELECT p.id, c.id, 4.0000, 'PCS', 20, 'system', CURRENT_TIMESTAMP
FROM parts p, parts c WHERE p.part_number = 'TP-1200' AND c.part_number = 'TP-1400';

INSERT INTO bom_lines (parent_part_id, child_part_id, quantity, unit, find_number, created_by, created_at)
SELECT p.id, c.id, 1.0000, 'PCS', 30, 'system', CURRENT_TIMESTAMP
FROM parts p, parts c WHERE p.part_number = 'TP-1100' AND c.part_number = 'TP-1300';

INSERT INTO sequence_counter (seq_name, counter_value) VALUES ('ECN', 0);
