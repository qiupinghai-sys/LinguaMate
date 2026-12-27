package com.linguamate.course;

import com.linguamate.TestDatabaseGuard;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@ContextConfiguration(initializers=TestDatabaseGuard.class)
@Transactional
class LessonImporterTest {
    @Autowired LessonImporter importer;
    @Autowired JdbcTemplate db;
    static final String BOOK="""
        {"scenes":[{"code":"QA","title":"Test","role":"server"}],"lessons":[
        {"code":"qa-book","version":1,"title":"Hello","level":"N5","category":"cold","summary":"tea",
        "connection":"a","explanation":"b","usage":"c","commonErrors":"d","scenes":["QA"],
        "examples":[{"japanese":"水","chinese":"水"}],"questions":[
        {"kind":"SINGLE","prompt":"one","options":[{"id":"A","text":"a"},{"id":"B","text":"b"},{"id":"C","text":"c"}],
        "answers":["A"],"gradingMode":"RULE","rubric":"r","explanation":"e"},
        {"kind":"BLANK","prompt":"two","options":[],"answers":["x"],"gradingMode":"RULE","rubric":"r","explanation":"e"},
        {"kind":"SENTENCE","prompt":"three","options":[],"answers":["y"],"gradingMode":"AI","rubric":"r","explanation":"e"}]}]}
        """;
    @Test void versions() {
        assertThat(importer.run(BOOK,false)).isEqualTo(importer.run(BOOK,true));
        assertThat(importer.run(BOOK,true)).containsExactly("UNCHANGED qa-book v1");
        String next=BOOK.replace(":1,",":2,").replace("Hello","World");
        assertThat(importer.run(next,true).getFirst()).contains("title");
        assertThat(importer.history("qa-book",1).title()).isEqualTo("Hello");
        assertThat(importer.history("qa-book",2).title()).isEqualTo("World");
        assertThatThrownBy(()->importer.run(BOOK,true)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void rejectsInvalid() {
        for(String bad:new String[]{BOOK.replace("[\"A\"]","[\"Z\"]"),BOOK.replace("BLANK","OTHER"),
                BOOK.replace("\"B\"","\"A\""),BOOK.replace(":1,",":0,")})
            assertThatThrownBy(()->importer.parse(bad)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void rollback() {
        importer.run(BOOK,true);
        String conflict=BOOK.replace("Hello","Different").replace("{\"code\":\"QA\"", """
            {"code":"QA_EXTRA","title":"extra","role":"test"},{"code":"QA"
            """);
        assertThatThrownBy(()->importer.run(conflict,true)).isInstanceOf(IllegalArgumentException.class);
        assertThat(db.queryForList("SELECT id FROM conversation_scenarios WHERE code='QA_EXTRA'")).hasSize(1);
        org.springframework.test.context.transaction.TestTransaction.end();
        assertThat(db.queryForList("SELECT id FROM conversation_scenarios WHERE code='QA_EXTRA'")).isEmpty();
    }
}
