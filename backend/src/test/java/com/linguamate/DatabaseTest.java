package com.linguamate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.*;

@ActiveProfiles("test")
@org.springframework.test.context.ContextConfiguration(initializers = TestDatabaseGuard.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Transactional
class DatabaseTest {
    @Autowired JdbcTemplate sql;

    void rejected(String query, int error) {
        assertThatThrownBy(() -> sql.update(query))
            .isInstanceOf(DataAccessException.class)
            .rootCause().isInstanceOfSatisfying(java.sql.SQLException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(error));
    }

    @Test void db01Schema() {
        assertThat(sql.queryForObject("SELECT @@session.time_zone", String.class)).isEqualTo("+00:00");
        assertThat(sql.queryForObject("""
            SELECT count(*) FROM information_schema.columns WHERE table_schema=database()
            AND table_name <> 'flyway_schema_history' AND data_type='timestamp' AND datetime_precision=3
            """,Integer.class)).isEqualTo(38);
        assertThat(sql.queryForObject("""
            SELECT count(*) FROM information_schema.columns WHERE table_schema=database()
            AND data_type IN ('date','datetime','time')
            """,Integer.class)).isZero();
        assertThat(sql.queryForObject("select database()", String.class)).isEqualTo("linguamate_test");
        assertThat(sql.queryForObject("select count(*) from information_schema.tables where table_schema=database() and table_name <> 'flyway_schema_history'", Integer.class)).isEqualTo(16);
        String count = "select count(*) from information_schema.table_constraints where table_schema=database() and constraint_type=?";
        assertThat(sql.queryForObject(count, Integer.class, "FOREIGN KEY")).isEqualTo(22);
        assertThat(sql.queryForObject(count, Integer.class, "CHECK")).isEqualTo(34);
        assertThat(sql.queryForObject("select count(*) from flyway_schema_history where version='1' and success=1", Integer.class)).isOne();
    }

    @Test void db02And03VersionAndOwnership() {
        sql.update("insert into users(id,email,password_hash,status) values (1,'a@example.org','x','ACTIVE'),(2,'b@example.org','x','ACTIVE')");
        sql.update("insert into grammar_courses(id,code) values(1,'test')");
        String version = "insert into course_versions(id,course_id,version_no,title,jlpt_level,category,summary,connection_rule,explanation_zh,usage_notes,common_errors,status,published_at) values(?,1,?,'title','N5','a','b','c','d','e','f','PUBLISHED',now())";
        sql.update(version,1,1);
        sql.update("insert into exercise_sessions(id,user_id,version_id,request_id,status,question_count) values(1,1,1,'abc','IN_PROGRESS',3)");
        assertThatThrownBy(() -> sql.update(version,2,2)).isInstanceOf(org.springframework.dao.DuplicateKeyException.class);
        sql.update("update course_versions set status='ARCHIVED' where id=1");
        sql.update(version,2,2);
        sql.update("insert into grammar_exercises(id,version_id,position_no,kind,prompt_text,answer_key,grading_mode,rubric,explanation) values (1,1,1,'BLANK','a','[]','RULE','b','c'),(2,2,1,'BLANK','a','[]','RULE','b','c')");
        String insert = "insert into exercise_attempts(id,session_id,user_id,version_id,exercise_id,position_no,question_snapshot,status) values ";
        rejected(insert + "(1,1,2,1,1,1,'{}','UNANSWERED')",1452);
        rejected(insert + "(1,1,1,1,2,1,'{}','UNANSWERED')",1452);
        sql.update(insert + "(1,1,1,1,1,1,'{}','UNANSWERED')");
        assertThat(sql.queryForObject("select version_id from exercise_sessions where id=1", Long.class)).isEqualTo(1L);
        db05ExclusiveSources();
    }

    private void db05ExclusiveSources() {
        String insert = "insert into error_records(user_id,error_no,kind,original_text,corrected_text,explanation,occurred_at,attempt_id,message_id) values (1,1,'GRAMMAR','a','b','c',now(),";
        rejected(insert + "NULL,NULL)",3819);
        rejected(insert + "1,1)",3819);
        sql.update(insert + "1,NULL)");
        sql.update("insert into conversation_scenarios(id,code,title,role_prompt,enabled) values(1,'test','a','b',1)");
        sql.update("insert into conversations(id,user_id,scenario_id,scenario_snapshot,jlpt_level,request_id,status) values(1,1,1,'{}','N5','a','ACTIVE')");
        sql.update("insert into conversation_messages(id,conversation_id,user_id,seq_no,speaker,request_id,status,body) values(1,1,1,1,'USER','a','SENT','a')");
        sql.update(insert + "NULL,1)");
    }
}
