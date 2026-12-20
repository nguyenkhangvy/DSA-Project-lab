CREATE TABLE IF NOT EXISTS app_checkpoint (
  id TINYINT PRIMARY KEY,
  revision BIGINT NOT NULL,
  payload LONGBLOB NOT NULL,
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS activity (
  event_id BIGINT PRIMARY KEY,
  hospital_id TINYINT NOT NULL,
  visit_id INT NULL,
  simulated_at DATETIME NOT NULL,
  detail TEXT NOT NULL,
  INDEX by_visit (visit_id),
  INDEX by_hospital (hospital_id, simulated_at)
) ENGINE=InnoDB;
