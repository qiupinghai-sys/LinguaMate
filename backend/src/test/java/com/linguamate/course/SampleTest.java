package com.linguamate.course;

import java.nio.file.*;
import com.linguamate.TestDatabaseGuard;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.*;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@ContextConfiguration(initializers=TestDatabaseGuard.class)
@Transactional
class SampleTest {
    @Autowired LessonImporter importer;
    @Test void starterCourse() throws Exception {
        String source=Files.readString(Path.of("../content/starter.json"));
        var lessons=importer.parse(source).lessons();
        assertThat(lessons).hasSize(25);
        importer.run(source,true);
        for (var lesson:lessons) {
            assertThat(lesson.examples()).hasSize(2);
            assertThat(lesson.questions()).extracting(q->q.kind().name()).containsExactly(
                "SINGLE","SINGLE","BLANK","BLANK","BLANK","BLANK","SENTENCE","SENTENCE","SENTENCE","SENTENCE");
            assertThat(importer.history(lesson.code(),lesson.version())).isEqualTo(lesson);
        }
    }
    @Test void roundTrip() throws Exception {
        String source=Files.readString(Path.of("../content/n5.json"));
        var lessons=importer.parse(source).lessons();
        assertThat(lessons).hasSize(3);
        importer.run(source,true);
        for(var lesson:lessons) {
            assertThat(lesson.level()).isEqualTo("N5");
            assertThat(lesson.scenes()).contains("RESTAURANT");
            assertThat(lesson.examples()).hasSizeGreaterThanOrEqualTo(3);
            assertThat(lesson.questions()).hasSize(6).extracting(q->q.kind().name())
                .containsExactly("SINGLE","SINGLE","BLANK","BLANK","SENTENCE","SENTENCE");
            assertThat(importer.history(lesson.code(),lesson.version())).isEqualTo(lesson);
        }
    }
}
