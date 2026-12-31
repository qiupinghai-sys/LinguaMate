-- Only additive tables. Existing sessions keep their original snapshot and no inferred results.
CREATE TABLE lesson_plans (
  version_id BIGINT PRIMARY KEY,
  series VARCHAR(40) NOT NULL,
  lesson_no INT NOT NULL CHECK (lesson_no > 0),
  FOREIGN KEY (version_id) REFERENCES course_versions(id),
  INDEX (series,lesson_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE grammar_points (
  point_code VARCHAR(64) PRIMARY KEY
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE lesson_grammar_points (
  version_id BIGINT NOT NULL,
  point_code VARCHAR(64) NOT NULL,
  position_no INT NOT NULL,
  title VARCHAR(160) NOT NULL,
  tier VARCHAR(12) NOT NULL CHECK (tier IN ('CORE','SUPPORT')),
  difficulty INT NOT NULL CHECK (difficulty BETWEEN 1 AND 3),
  goal TEXT NOT NULL,
  explanation TEXT NOT NULL,
  PRIMARY KEY (version_id,point_code),
  UNIQUE (version_id,position_no),
  FOREIGN KEY (version_id) REFERENCES lesson_plans(version_id),
  FOREIGN KEY (point_code) REFERENCES grammar_points(point_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE vocabulary (
  word_code VARCHAR(64) PRIMARY KEY,
  spelling VARCHAR(128) NOT NULL,
  reading VARCHAR(128) NOT NULL,
  sense VARCHAR(64) NOT NULL,
  UNIQUE (spelling,reading,sense)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE lesson_vocabulary (
  version_id BIGINT NOT NULL,
  word_code VARCHAR(64) NOT NULL,
  position_no INT NOT NULL,
  meaning TEXT NOT NULL,
  PRIMARY KEY(version_id,word_code),
  UNIQUE(version_id,position_no),
  FOREIGN KEY(version_id) REFERENCES lesson_plans(version_id),
  FOREIGN KEY(word_code) REFERENCES vocabulary(word_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE exercise_grammar_points (
  version_id BIGINT NOT NULL,
  exercise_id BIGINT NOT NULL,
  point_code VARCHAR(64) NOT NULL,
  priority_no INT NOT NULL CHECK(priority_no > 0),
  PRIMARY KEY(version_id,exercise_id,point_code),
  UNIQUE(exercise_id,priority_no),
  FOREIGN KEY(exercise_id,version_id) REFERENCES grammar_exercises(id,version_id),
  FOREIGN KEY(version_id,point_code) REFERENCES lesson_grammar_points(version_id,point_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE media_assets (
  version_id BIGINT NOT NULL,
  asset_code VARCHAR(64) NOT NULL,
  position_no INT NOT NULL,
  mime VARCHAR(32) NOT NULL,
  source_note VARCHAR(255) NOT NULL,
  license_note VARCHAR(255) NOT NULL,
  payload MEDIUMBLOB NOT NULL,
  PRIMARY KEY(version_id,asset_code),
  UNIQUE(version_id,position_no),
  FOREIGN KEY(version_id) REFERENCES lesson_plans(version_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE skill_tasks (
  version_id BIGINT NOT NULL,
  task_code VARCHAR(64) NOT NULL,
  position_no INT NOT NULL,
  point_code VARCHAR(64) NOT NULL,
  skill VARCHAR(16) NOT NULL CHECK(skill IN ('LISTENING','SPEAKING')),
  prompt VARCHAR(500) NOT NULL,
  asset_code VARCHAR(64),
  accepted JSON NOT NULL,
  PRIMARY KEY(version_id,task_code),
  UNIQUE(version_id,position_no),
  FOREIGN KEY(version_id,point_code) REFERENCES lesson_grammar_points(version_id,point_code),
  FOREIGN KEY(version_id,asset_code) REFERENCES media_assets(version_id,asset_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE study_progress (
  session_id BIGINT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  version_id BIGINT NOT NULL,
  revision BIGINT NOT NULL DEFAULT 0,
  step_kind VARCHAR(12) NOT NULL CHECK(step_kind IN ('WRITTEN','TASK','REPEAT','DONE')),
  position_no INT NOT NULL CHECK(position_no > 0),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  INDEX(user_id,updated_at),
  FOREIGN KEY(session_id,user_id,version_id) REFERENCES exercise_sessions(id,user_id,version_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE skill_attempts (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  session_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  version_id BIGINT NOT NULL,
  request_id VARCHAR(64) NOT NULL,
  fingerprint BINARY(32) NOT NULL,
  revision BIGINT NOT NULL,
  task_code VARCHAR(64),
  repeat_no INT,
  input_mode VARCHAR(12) NOT NULL CHECK(input_mode IN ('VOICE','TEXT','NONE')),
  assisted BOOLEAN NOT NULL,
  outcome VARCHAR(24) NOT NULL CHECK(outcome IN ('SKIPPED','UNRECOGNIZED','WRONG','PASSED')),
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  CHECK ((task_code IS NULL AND repeat_no IN (1,2) AND repeat_no IS NOT NULL)
      OR (task_code IS NOT NULL AND repeat_no IS NULL)),
  UNIQUE(user_id,request_id),
  INDEX(session_id,id),
  FOREIGN KEY(session_id,user_id,version_id) REFERENCES exercise_sessions(id,user_id,version_id),
  FOREIGN KEY(version_id,task_code) REFERENCES skill_tasks(version_id,task_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE grammar_mastery (
  user_id BIGINT NOT NULL,
  version_id BIGINT NOT NULL,
  point_code VARCHAR(64) NOT NULL,
  skill VARCHAR(16) NOT NULL,
  evaluated INT UNSIGNED NOT NULL,
  independent_passes INT UNSIGNED NOT NULL,
  CHECK(independent_passes <= evaluated),
  PRIMARY KEY(user_id,version_id,point_code,skill),
  FOREIGN KEY(user_id) REFERENCES users(id),
  FOREIGN KEY(version_id,point_code) REFERENCES lesson_grammar_points(version_id,point_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
