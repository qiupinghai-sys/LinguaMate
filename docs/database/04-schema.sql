-- LinguaMate LM-DB-04 | MySQL 8.0.16+ | empty schema only
SET NAMES utf8mb4;
SET time_zone = '+00:00';

CREATE TABLE users (
  session_version BIGINT NOT NULL DEFAULT 0,
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  email VARCHAR(254) NOT NULL  COMMENT '规范化登录邮箱',
  password_hash VARCHAR(255) NOT NULL  COMMENT '密码哈希',
  display_name VARCHAR(30) NULL  COMMENT '显示名',
  jlpt_level VARCHAR(2) NULL  COMMENT '默认难度',
  status VARCHAR(16) NOT NULL  COMMENT 'PENDING/ACTIVE/DISABLED',
  verified_at TIMESTAMP(3) NULL  COMMENT '邮箱验证时间',
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  CHECK (status IN ('PENDING','ACTIVE','DISABLED')),
  UNIQUE KEY ix_users_2 (email),
  CHECK (jlpt_level IN ('N5','N4','N3'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='用户账号';

CREATE TABLE email_verification_tokens (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  user_id BIGINT NOT NULL  COMMENT '账号',
  token_hash BINARY(32) NOT NULL  COMMENT '令牌摘要',
  purpose VARCHAR(16) NOT NULL  COMMENT 'SIGNUP/EMAIL_CHANGE',
  target_email VARCHAR(254) NOT NULL  COMMENT '待验证邮箱',
  expires_at TIMESTAMP(3) NOT NULL  COMMENT '失效时间',
  used_at TIMESTAMP(3) NULL  COMMENT '使用时间',
  revoked_at TIMESTAMP(3) NULL  COMMENT '重发或取消时间',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  CONSTRAINT fk_email_verification_tokens_1 FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CHECK (purpose IN ('SIGNUP','EMAIL_CHANGE')),
  UNIQUE KEY ix_email_verification_tokens_3 (token_hash),
  KEY ix_email_verification_tokens_4 (user_id,purpose,expires_at),
  CHECK (expires_at > created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='邮箱验证及变更';

CREATE TABLE password_reset_tokens (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  user_id BIGINT NOT NULL  COMMENT '账号',
  token_hash BINARY(32) NOT NULL  COMMENT '令牌摘要',
  expires_at TIMESTAMP(3) NOT NULL  COMMENT '失效时间',
  used_at TIMESTAMP(3) NULL  COMMENT '使用时间',
  revoked_at TIMESTAMP(3) NULL  COMMENT '撤销时间',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  CONSTRAINT fk_password_reset_tokens_1 FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY ix_password_reset_tokens_2 (token_hash),
  KEY ix_password_reset_tokens_3 (user_id,expires_at),
  CHECK (expires_at > created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='密码重置';

CREATE TABLE grammar_courses (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  code VARCHAR(64) NOT NULL  COMMENT '稳定课程编码',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  UNIQUE KEY ix_grammar_courses_1 (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='课程主档';

CREATE TABLE course_versions (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  course_id BIGINT NOT NULL  COMMENT '所属课程',
  version_no INT UNSIGNED NOT NULL  COMMENT '版本号',
  title VARCHAR(120) NOT NULL  COMMENT '语法名',
  jlpt_level VARCHAR(2) NOT NULL  COMMENT 'N5/N4/N3',
  category VARCHAR(60) NOT NULL  COMMENT '语法分类',
  summary VARCHAR(255) NOT NULL  COMMENT '列表简述',
  connection_rule TEXT NOT NULL  COMMENT '接续方式',
  explanation_zh TEXT NOT NULL  COMMENT '中文讲解',
  usage_notes TEXT NOT NULL  COMMENT '使用场景',
  common_errors TEXT NOT NULL  COMMENT '常见错误',
  comparison TEXT NULL  COMMENT '相似语法比较',
  status VARCHAR(16) NOT NULL  COMMENT 'DRAFT/PUBLISHED/ARCHIVED',
  published_at TIMESTAMP(3) NULL  COMMENT '发布时间',
  live_course_id BIGINT GENERATED ALWAYS AS (CASE WHEN status='PUBLISHED' THEN course_id END) STORED COMMENT '当前发布版本唯一键',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  CONSTRAINT fk_course_versions_1 FOREIGN KEY (course_id) REFERENCES grammar_courses (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CHECK (jlpt_level IN ('N5','N4','N3')),
  CHECK (status IN ('DRAFT','PUBLISHED','ARCHIVED')),
  UNIQUE KEY ix_course_versions_4 (course_id,version_no),
  UNIQUE KEY ix_course_versions_5 (live_course_id),
  KEY ix_course_versions_6 (status,jlpt_level,category),
  CHECK (version_no > 0),
  CHECK (status <> 'PUBLISHED' OR published_at IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='课程版本';

CREATE TABLE grammar_examples (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  version_id BIGINT NOT NULL  COMMENT '课程版本',
  position_no INT UNSIGNED NOT NULL  COMMENT '排序',
  sentence_ja TEXT NOT NULL  COMMENT '日语原句',
  translation_zh TEXT NOT NULL  COMMENT '中文译文',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  CONSTRAINT fk_grammar_examples_1 FOREIGN KEY (version_id) REFERENCES course_versions (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY ix_grammar_examples_2 (version_id,position_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='双语例句';

CREATE TABLE grammar_exercises (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  version_id BIGINT NOT NULL  COMMENT '课程版本',
  position_no INT UNSIGNED NOT NULL  COMMENT '题序',
  kind VARCHAR(16) NOT NULL  COMMENT 'SINGLE/BLANK/SENTENCE',
  prompt_text TEXT NOT NULL  COMMENT '题干',
  options_json JSON NULL  COMMENT '选项编号及文本',
  answer_key JSON NOT NULL  COMMENT '允许答案或参考表达',
  grading_mode VARCHAR(8) NOT NULL  COMMENT 'RULE/AI',
  rubric TEXT NOT NULL  COMMENT '判分依据',
  explanation TEXT NOT NULL  COMMENT '标准解释',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  CONSTRAINT fk_grammar_exercises_1 FOREIGN KEY (version_id) REFERENCES course_versions (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CHECK (kind IN ('SINGLE','BLANK','SENTENCE')),
  CHECK (grading_mode IN ('RULE','AI')),
  UNIQUE KEY ix_grammar_exercises_4 (version_id,position_no),
  UNIQUE KEY ix_grammar_exercises_5 (id,version_id),
  CHECK (kind <> 'SINGLE' OR (options_json IS NOT NULL AND grading_mode='RULE')),
  CHECK (kind <> 'SENTENCE' OR grading_mode='AI')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='审核题库';

CREATE TABLE conversation_scenarios (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  code VARCHAR(64) NOT NULL  COMMENT '稳定编码',
  title VARCHAR(80) NOT NULL  COMMENT '情境名称',
  role_prompt TEXT NOT NULL  COMMENT '角色和任务',
  enabled BOOLEAN NOT NULL  COMMENT '是否开放',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  UNIQUE KEY ix_conversation_scenarios_1 (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='会话情境';

CREATE TABLE course_scenarios (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  version_id BIGINT NOT NULL  COMMENT '课程版本',
  scenario_id BIGINT NOT NULL  COMMENT '情境',
  priority_no INT UNSIGNED NOT NULL  COMMENT '越小越优先',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  CONSTRAINT fk_course_scenarios_1 FOREIGN KEY (version_id) REFERENCES course_versions (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_course_scenarios_2 FOREIGN KEY (scenario_id) REFERENCES conversation_scenarios (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY ix_course_scenarios_3 (version_id,scenario_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='课程推荐情境';

CREATE TABLE learning_records (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  user_id BIGINT NOT NULL  COMMENT '学习者',
  course_id BIGINT NOT NULL  COMMENT '稳定课程',
  status VARCHAR(16) NOT NULL  COMMENT 'IN_PROGRESS/COMPLETED',
  last_studied_at TIMESTAMP(3) NOT NULL  COMMENT '最近学习时间',
  completed_at TIMESTAMP(3) NULL  COMMENT '首次完成时间',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  CONSTRAINT fk_learning_records_1 FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_learning_records_2 FOREIGN KEY (course_id) REFERENCES grammar_courses (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CHECK (status IN ('IN_PROGRESS','COMPLETED')),
  UNIQUE KEY ix_learning_records_4 (user_id,course_id),
  KEY ix_learning_records_5 (user_id,last_studied_at),
  CHECK ((status='COMPLETED') = (completed_at IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='学习进度';

CREATE TABLE exercise_sessions (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  user_id BIGINT NOT NULL  COMMENT '学习者',
  version_id BIGINT NOT NULL  COMMENT '固定课程版本',
  request_id VARCHAR(64) NOT NULL  COMMENT '创建请求标识',
  status VARCHAR(16) NOT NULL  COMMENT 'IN_PROGRESS/COMPLETED',
  question_count INT UNSIGNED NOT NULL  COMMENT '本轮题数',
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最近活动',
  completed_at TIMESTAMP(3) NULL  COMMENT '全部批改时间',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  CONSTRAINT fk_exercise_sessions_1 FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_exercise_sessions_2 FOREIGN KEY (version_id) REFERENCES course_versions (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CHECK (status IN ('IN_PROGRESS','COMPLETED')),
  UNIQUE KEY ix_exercise_sessions_4 (user_id,request_id),
  UNIQUE KEY ix_exercise_sessions_5 (id,user_id,version_id),
  KEY ix_exercise_sessions_6 (user_id,status,updated_at),
  CHECK (question_count BETWEEN 3 AND 5),
  CHECK ((status='COMPLETED') = (completed_at IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='练习轮次';

CREATE TABLE exercise_attempts (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  session_id BIGINT NOT NULL  COMMENT '所属轮次',
  user_id BIGINT NOT NULL  COMMENT '所属用户',
  version_id BIGINT NOT NULL  COMMENT '课程版本',
  exercise_id BIGINT NOT NULL  COMMENT '原题',
  position_no INT UNSIGNED NOT NULL  COMMENT '轮内序号',
  question_snapshot JSON NOT NULL  COMMENT '题面、答案及判分依据',
  answer_text TEXT NULL  COMMENT '选项编号或原始答案',
  request_id VARCHAR(64) NULL  COMMENT '提交请求标识',
  status VARCHAR(16) NOT NULL  COMMENT 'UNANSWERED/PENDING/GRADED/FAILED',
  feedback JSON NULL  COMMENT '判定、自然度、目标使用、解释和建议',
  submitted_at TIMESTAMP(3) NULL  COMMENT '提交时间',
  graded_at TIMESTAMP(3) NULL  COMMENT '批改完成时间',
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '状态变化时间',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  CHECK (status IN ('UNANSWERED','PENDING','GRADED','FAILED')),
  UNIQUE KEY ix_exercise_attempts_2 (session_id,position_no),
  UNIQUE KEY ix_exercise_attempts_3 (session_id,exercise_id),
  UNIQUE KEY ix_exercise_attempts_4 (user_id,request_id),
  UNIQUE KEY ix_exercise_attempts_5 (id,user_id),
  CONSTRAINT fk_exercise_attempts_6 FOREIGN KEY (session_id,user_id,version_id) REFERENCES exercise_sessions (id,user_id,version_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_exercise_attempts_7 FOREIGN KEY (exercise_id,version_id) REFERENCES grammar_exercises (id,version_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CHECK (position_no BETWEEN 1 AND 5),
  CHECK (status='UNANSWERED' OR (answer_text IS NOT NULL AND request_id IS NOT NULL AND submitted_at IS NOT NULL)),
  CHECK (status<>'GRADED' OR (feedback IS NOT NULL AND graded_at IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='轮次题目及作答';

CREATE TABLE conversations (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  user_id BIGINT NOT NULL  COMMENT '学习者',
  scenario_id BIGINT NOT NULL  COMMENT '对话情境',
  scenario_snapshot JSON NOT NULL  COMMENT '情境名称与角色配置',
  version_id BIGINT NULL  COMMENT '可选目标课程版本',
  jlpt_level VARCHAR(2) NOT NULL  COMMENT 'N5/N4/N3',
  request_id VARCHAR(64) NOT NULL  COMMENT '创建请求标识',
  finish_request_id VARCHAR(64) NULL  COMMENT '结束请求标识',
  status VARCHAR(20) NOT NULL  COMMENT 'ACTIVE/REVIEW_PENDING/REVIEW_FAILED/COMPLETED',
  review_json JSON NULL  COMMENT '新词、建议、目标达成和总结',
  ended_at TIMESTAMP(3) NULL  COMMENT '锁定消息时间',
  reviewed_at TIMESTAMP(3) NULL  COMMENT '总结成功时间',
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最近变化',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  CONSTRAINT fk_conversations_1 FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_conversations_2 FOREIGN KEY (scenario_id) REFERENCES conversation_scenarios (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_conversations_3 FOREIGN KEY (version_id) REFERENCES course_versions (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CHECK (jlpt_level IN ('N5','N4','N3')),
  CHECK (status IN ('ACTIVE','REVIEW_PENDING','REVIEW_FAILED','COMPLETED')),
  UNIQUE KEY ix_conversations_6 (user_id,request_id),
  UNIQUE KEY ix_conversations_7 (user_id,finish_request_id),
  UNIQUE KEY ix_conversations_8 (id,user_id),
  KEY ix_conversations_9 (user_id,updated_at),
  CHECK ((status='ACTIVE') = (ended_at IS NULL)),
  CHECK (status<>'COMPLETED' OR (review_json IS NOT NULL AND reviewed_at IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='会话与总结';

CREATE TABLE conversation_messages (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  conversation_id BIGINT NOT NULL  COMMENT '所属会话',
  user_id BIGINT NOT NULL  COMMENT '会话所有人',
  seq_no INT UNSIGNED NOT NULL  COMMENT '会话内序号',
  speaker VARCHAR(12) NOT NULL  COMMENT 'USER/ASSISTANT',
  body TEXT NULL  COMMENT '消息原文',
  hint_text TEXT NULL  COMMENT '可选提示',
  request_id VARCHAR(64) NOT NULL  COMMENT '轮次请求标识',
  status VARCHAR(12) NOT NULL  COMMENT 'PENDING/SENT/FAILED',
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '状态变化时间',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  CHECK (speaker IN ('USER','ASSISTANT')),
  CHECK (status IN ('PENDING','SENT','FAILED')),
  UNIQUE KEY ix_conversation_messages_3 (conversation_id,seq_no),
  UNIQUE KEY ix_conversation_messages_4 (user_id,request_id,speaker),
  UNIQUE KEY ix_conversation_messages_5 (id,user_id),
  CONSTRAINT fk_conversation_messages_6 FOREIGN KEY (conversation_id,user_id) REFERENCES conversations (id,user_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CHECK (status<>'SENT' OR body IS NOT NULL),
  CHECK (speaker<>'USER' OR status='SENT')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='对话消息';

CREATE TABLE error_records (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  user_id BIGINT NOT NULL  COMMENT '学习者',
  attempt_id BIGINT NULL  COMMENT '来源作答',
  message_id BIGINT NULL  COMMENT '来源消息',
  version_id BIGINT NULL  COMMENT '关联语法版本',
  error_no INT UNSIGNED NOT NULL  COMMENT '来源内错误序号',
  kind VARCHAR(16) NOT NULL  COMMENT 'GRAMMAR/UNNATURAL',
  original_text TEXT NOT NULL  COMMENT '原句快照',
  corrected_text TEXT NOT NULL  COMMENT '修正快照',
  explanation TEXT NOT NULL  COMMENT '中文原因',
  occurred_at TIMESTAMP(3) NOT NULL  COMMENT '原始发生时间',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  CONSTRAINT fk_error_records_1 FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_error_records_2 FOREIGN KEY (version_id) REFERENCES course_versions (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CHECK (kind IN ('GRAMMAR','UNNATURAL')),
  UNIQUE KEY ix_error_records_4 (attempt_id,error_no),
  UNIQUE KEY ix_error_records_5 (message_id,error_no),
  KEY ix_error_records_6 (user_id,occurred_at),
  CONSTRAINT fk_error_records_7 FOREIGN KEY (attempt_id,user_id) REFERENCES exercise_attempts (id,user_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_error_records_8 FOREIGN KEY (message_id,user_id) REFERENCES conversation_messages (id,user_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CHECK ((attempt_id IS NULL) <> (message_id IS NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='个人错误';

CREATE TABLE ai_usage_logs (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  user_id BIGINT NULL  COMMENT '学习者，内容生成任务可空',
  request_id VARCHAR(64) NOT NULL  COMMENT '全局逻辑任务编号',
  attempt_no INT UNSIGNED NOT NULL  COMMENT '供应商调用序号',
  feature VARCHAR(20) NOT NULL  COMMENT 'EXPLAIN/GENERATE/GRADE/CHAT/REVIEW',
  provider VARCHAR(64) NOT NULL  COMMENT '供应商',
  model_name VARCHAR(128) NOT NULL  COMMENT '模型',
  prompt_version VARCHAR(64) NOT NULL  COMMENT '提示词版本',
  status VARCHAR(12) NOT NULL  COMMENT 'PENDING/SUCCESS/FAILED/TIMEOUT',
  input_tokens INT UNSIGNED NULL  COMMENT '输入量',
  output_tokens INT UNSIGNED NULL  COMMENT '输出量',
  latency_ms INT UNSIGNED NULL  COMMENT '耗时毫秒',
  cost_usd DECIMAL(14,8) NULL  COMMENT '估算美元成本',
  error_code VARCHAR(64) NULL  COMMENT '脱敏错误代号',
  finished_at TIMESTAMP(3) NULL  COMMENT '完成时间',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  CONSTRAINT fk_ai_usage_logs_1 FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CHECK (feature IN ('EXPLAIN','GENERATE','GRADE','CHAT','REVIEW')),
  CHECK (status IN ('PENDING','SUCCESS','FAILED','TIMEOUT')),
  UNIQUE KEY ix_ai_usage_logs_4 (request_id,attempt_no),
  KEY ix_ai_usage_logs_5 (user_id,feature,created_at),
  KEY ix_ai_usage_logs_6 (status,created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='模型调用流水';

