CREATE TABLE exercise_answer_history (
  attempt_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  request_id VARCHAR(64) NOT NULL,
  answer_text TEXT NOT NULL,
  feedback JSON NULL,
  submitted_at TIMESTAMP(3) NOT NULL,
  PRIMARY KEY (user_id,request_id),
  KEY (user_id,submitted_at),
  FOREIGN KEY (attempt_id,user_id) REFERENCES exercise_attempts(id,user_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs;
