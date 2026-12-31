package com.linguamate.course;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;

public record LessonBook(
        @NotEmpty List<@Valid @NotNull Scene> scenes,
        @NotEmpty List<@Valid @NotNull Lesson> lessons) {
    public record Scene(@NotNull @Pattern(regexp="[A-Z0-9_]{1,64}") String code,
                        @NotBlank @Size(max=80) String title, @NotBlank String role) {}
    public record Lesson(
        @NotNull @Pattern(regexp="[a-z0-9-]{1,64}") String code, @Positive int version,
        @NotBlank @Size(max=120) String title, @NotNull @Pattern(regexp="N[345]") String level,
        @NotBlank @Size(max=60) String category, @NotBlank @Size(max=255) String summary,
        @NotBlank String connection, @NotBlank String explanation, @NotBlank String usage,
        @NotBlank String commonErrors, String comparison,
        @NotEmpty List<@NotBlank String> scenes,
        @NotEmpty List<@Valid @NotNull Example> examples,
        @NotNull @Size(min=1,max=500) List<@Valid @NotNull Question> questions,
        @Valid LessonPlan plan) {}
    public record Example(@NotBlank String japanese,@NotBlank String chinese) {}
    public record Option(@NotBlank String id,@NotBlank String text) {}
    public enum Kind { SINGLE, BLANK, SENTENCE }
    public enum Mode { RULE, AI }
    public record Question(
        @NotNull Kind kind, @NotBlank String prompt,
        @NotNull List<@Valid @NotNull Option> options, @NotEmpty List<@NotBlank String> answers,
        @NotNull Mode gradingMode, @NotBlank String rubric, @NotBlank String explanation, @Valid ExerciseSpec spec) {
        void check() {
            unique(answers);
            if(spec!=null){spec.check(this);return;}
            if (kind == Kind.SINGLE) {
                var ids = options.stream().map(Option::id).toList();
                unique(ids);
                unique(options.stream().map(Option::text).toList());
                if (ids.size()<3 || ids.size()>4 || gradingMode!=Mode.RULE || answers.size()!=1
                        || !ids.contains(answers.getFirst()))
                    throw new IllegalArgumentException("Invalid single choice: "+prompt);
            } else if (!options.isEmpty() || (kind==Kind.SENTENCE && gradingMode!=Mode.AI))
                throw new IllegalArgumentException("Invalid grading mode or options: "+prompt);
        }
    }

    private static void unique(List<String> keys) {
        if (keys.stream().map(String::strip).distinct().count()!=keys.size())
            throw new IllegalArgumentException("Duplicate code, option, prompt or answer");
    }

    void check() {
        var codes=scenes.stream().map(Scene::code).toList();
        unique(codes);
        unique(lessons.stream().map(Lesson::code).toList());
        unique(lessons.stream().map(Lesson::plan).filter(Objects::nonNull)
            .map(p->p.series()+"#"+p.lessonNo()).toList());
        for (var lesson:lessons) {
            unique(lesson.scenes());
            if (!codes.containsAll(lesson.scenes())) throw new IllegalArgumentException("Unknown scene for "+lesson.code());
            boolean pool=lesson.questions().stream().anyMatch(q->q.spec()!=null);
            if(pool && (lesson.plan()==null||lesson.questions().stream().anyMatch(q->q.spec()==null)))
                throw new IllegalArgumentException("Structured pool requires complete specs and links");
            if(!pool&&(lesson.questions().size()<3||lesson.questions().size()>10))
                throw new IllegalArgumentException("Legacy round requires 3 to 10 questions");
            unique(lesson.questions().stream().map(Question::prompt).toList());
            lesson.questions().forEach(Question::check);
            if(lesson.plan()!=null)lesson.plan().check(lesson.questions().size());
        }
    }
}
