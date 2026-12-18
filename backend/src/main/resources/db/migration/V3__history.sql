ALTER TABLE parking_slots ADD COLUMN created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6);
CREATE INDEX recorded_changes ON occupancy_events(slot_id,decision,recorded_at);
