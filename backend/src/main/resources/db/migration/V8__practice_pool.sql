ALTER TABLE grammar_exercises ADD COLUMN spec JSON NULL;
ALTER TABLE grammar_exercises DROP CHECK grammar_exercises_chk_4,
  ADD CONSTRAINT sentence_rule CHECK(kind <> 'SENTENCE' OR grading_mode='AI' OR
    (spec IS NOT NULL AND JSON_UNQUOTE(JSON_EXTRACT(spec,'$.type'))='PICTURE'));
ALTER TABLE exercise_sessions
  DROP CHECK starter_question_count,
  ADD COLUMN practice_mode VARCHAR(12) NOT NULL DEFAULT 'FULL',
  ADD COLUMN practice_scope VARCHAR(160) NOT NULL DEFAULT 'FULL',
  ADD CONSTRAINT pool_size CHECK (
    (practice_mode='FULL' AND question_count BETWEEN 3 AND 10)
    OR (practice_mode IN ('SHORT','SKILL') AND question_count BETWEEN 1 AND 5)
    OR (practice_mode='TEST' AND question_count=10)),
  ADD INDEX ix_pool_session(user_id,version_id,practice_scope,status);
-- Position within a drawn round stays 1..10. Bank position is independent.
