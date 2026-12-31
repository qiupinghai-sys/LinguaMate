ALTER TABLE exercise_sessions
  DROP CHECK session_question_count,
  ADD CONSTRAINT starter_question_count CHECK (question_count BETWEEN 3 AND 10);
ALTER TABLE exercise_attempts
  DROP CHECK attempt_position,
  ADD CONSTRAINT starter_attempt_position CHECK (position_no BETWEEN 1 AND 10);
