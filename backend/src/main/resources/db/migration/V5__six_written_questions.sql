ALTER TABLE exercise_sessions
  DROP CHECK exercise_sessions_chk_2,
  ADD CONSTRAINT session_question_count CHECK (question_count BETWEEN 3 AND 6);
ALTER TABLE exercise_attempts
  DROP CHECK exercise_attempts_chk_2,
  ADD CONSTRAINT attempt_position CHECK (position_no BETWEEN 1 AND 6);
