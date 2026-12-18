CREATE TABLE users (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(100) NOT NULL,
 email VARCHAR(254) NOT NULL UNIQUE, password_hash VARCHAR(255) NOT NULL,
 role VARCHAR(10) NOT NULL CHECK(role IN ('USER','ADMIN')),
 created_at DATETIME(6) DEFAULT CURRENT_TIMESTAMP(6)
);
CREATE TABLE vehicles (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, owner_id BIGINT NOT NULL, plate_key VARCHAR(24) NOT NULL UNIQUE,
 category VARCHAR(16) NOT NULL CHECK(category IN ('CAR','MOTORCYCLE','TRUCK')),
 FOREIGN KEY(owner_id) REFERENCES users(id)
);
CREATE TABLE parking_locations (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(120) NOT NULL UNIQUE,
 address VARCHAR(255) NOT NULL, time_zone VARCHAR(64) NOT NULL DEFAULT 'Asia/Kolkata'
);
CREATE TABLE parking_floors (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, location_id BIGINT NOT NULL, level_no INT NOT NULL,
 label VARCHAR(40) NOT NULL, UNIQUE(location_id,level_no),
 FOREIGN KEY(location_id) REFERENCES parking_locations(id)
);
CREATE TABLE parking_slots (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, floor_id BIGINT NOT NULL, code VARCHAR(24) NOT NULL,
 category VARCHAR(16) NOT NULL CHECK(category IN ('MOTORCYCLE','COMPACT','LARGE')),
 status VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE' CHECK(status IN ('AVAILABLE','RESERVED','OCCUPIED','OUT_OF_SERVICE')),
 manual_hold BOOLEAN NOT NULL DEFAULT FALSE, version BIGINT NOT NULL DEFAULT 0,
 changed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), UNIQUE(floor_id,code),
 INDEX lookup_slot(floor_id,status,category,code), FOREIGN KEY(floor_id) REFERENCES parking_floors(id)
);
CREATE TABLE parking_tickets (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, vehicle_id BIGINT NOT NULL, slot_id BIGINT NOT NULL,
 ticket_code CHAR(36) NOT NULL UNIQUE, entry_key CHAR(36) NOT NULL UNIQUE,
 entered_at DATETIME(6) NOT NULL, exited_at DATETIME(6), hourly_rate DECIMAL(10,2) NOT NULL, fee DECIMAL(10,2),
 active_vehicle_id BIGINT GENERATED ALWAYS AS (IF(exited_at IS NULL,vehicle_id,NULL)) STORED UNIQUE,
 active_slot_id BIGINT GENERATED ALWAYS AS (IF(exited_at IS NULL,slot_id,NULL)) STORED UNIQUE,
 CHECK(exited_at IS NULL OR exited_at >= entered_at), CHECK(hourly_rate >= 0 AND (fee IS NULL OR fee >= 0)),
 INDEX(vehicle_id,entered_at), INDEX(slot_id,entered_at),
 FOREIGN KEY(vehicle_id) REFERENCES vehicles(id), FOREIGN KEY(slot_id) REFERENCES parking_slots(id)
);
CREATE TABLE payments (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, ticket_id BIGINT NOT NULL, request_key CHAR(36) NOT NULL UNIQUE,
 amount DECIMAL(10,2) NOT NULL CHECK(amount>=0), status VARCHAR(12) NOT NULL CHECK(status IN ('FAILED','SUCCESS')),
 attempted_at DATETIME(6) NOT NULL,
 paid_ticket BIGINT GENERATED ALWAYS AS (IF(status='SUCCESS',ticket_id,NULL)) STORED UNIQUE,
 INDEX(attempted_at), FOREIGN KEY(ticket_id) REFERENCES parking_tickets(id)
);
CREATE TABLE camera_sources (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, floor_id BIGINT NOT NULL, code VARCHAR(40) NOT NULL UNIQUE,
 enabled BOOLEAN NOT NULL DEFAULT TRUE, config_version INT NOT NULL DEFAULT 1,
 FOREIGN KEY(floor_id) REFERENCES parking_floors(id)
);
CREATE TABLE camera_regions (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, camera_id BIGINT NOT NULL, slot_id BIGINT NOT NULL,
 config_version INT NOT NULL, polygon JSON NOT NULL, UNIQUE(camera_id,slot_id,config_version),
 FOREIGN KEY(camera_id) REFERENCES camera_sources(id), FOREIGN KEY(slot_id) REFERENCES parking_slots(id)
);
CREATE TABLE detection_runs (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, camera_id BIGINT NOT NULL, frame_key CHAR(64) NOT NULL,
 captured_at DATETIME(6) NOT NULL, received_at DATETIME(6) NOT NULL,
 config_version INT NOT NULL, model VARCHAR(80) NOT NULL, detections JSON NOT NULL,
 applied BOOLEAN NOT NULL DEFAULT FALSE, UNIQUE(camera_id,frame_key), INDEX(camera_id,captured_at),
 FOREIGN KEY(camera_id) REFERENCES camera_sources(id)
);
CREATE TABLE occupancy_events (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, slot_id BIGINT NOT NULL, run_id BIGINT, actor_id BIGINT, ticket_id BIGINT,
 source VARCHAR(12) NOT NULL, observed_at DATETIME(6) NOT NULL, recorded_at DATETIME(6) DEFAULT CURRENT_TIMESTAMP(6),
 prior_state VARCHAR(20) NOT NULL, proposed_state VARCHAR(20) NOT NULL,
 decision VARCHAR(16) NOT NULL, reason VARCHAR(100) NOT NULL, event_key VARCHAR(96) NOT NULL UNIQUE,
 INDEX(slot_id,observed_at), FOREIGN KEY(slot_id) REFERENCES parking_slots(id),
 FOREIGN KEY(run_id) REFERENCES detection_runs(id), FOREIGN KEY(actor_id) REFERENCES users(id),
 FOREIGN KEY(ticket_id) REFERENCES parking_tickets(id)
);
CREATE TABLE parking_demand_predictions (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, location_id BIGINT NOT NULL, issued_at DATETIME(6) NOT NULL,
 target_at DATETIME(6) NOT NULL, predicted_count INT NOT NULL, capacity INT NOT NULL,
 model_version VARCHAR(80) NOT NULL, UNIQUE(location_id,issued_at,target_at,model_version),
 CHECK(target_at>issued_at AND capacity>0 AND predicted_count BETWEEN 0 AND capacity),
 FOREIGN KEY(location_id) REFERENCES parking_locations(id)
);
