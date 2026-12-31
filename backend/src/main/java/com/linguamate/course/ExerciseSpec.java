package com.linguamate.course;

import jakarta.validation.constraints.*;
import java.util.*;

@com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
public record ExerciseSpec(
    @NotNull Type type,@NotNull @Pattern(regexp="GRAMMAR|READING|WRITING") String skill,
    @Min(1) @Max(3) int difficulty,@NotNull Boolean exam,
    @Size(max=200) String hint,@Pattern(regexp="EXACT|WIDTH|PUNCT") String normalize,
    Boolean kanaOnly,String base,String target,String group,String picture,String alt) {
    public enum Type { SINGLE, BLANK, PARTICLE, CONJUGATE, TRANSFORM, ORDER, PICTURE }
    private static void require(boolean valid){
        if(!valid)throw new IllegalArgumentException("Invalid exercise spec");
    }
    private static boolean present(String s){return s!=null&&!s.isBlank();}
    void check(LessonBook.Question q){
        var expected=switch(type){
            case SINGLE -> LessonBook.Kind.SINGLE;
            case PICTURE -> LessonBook.Kind.SENTENCE;
            default -> LessonBook.Kind.BLANK;
        };
        require(q.kind()==expected && q.gradingMode()==LessonBook.Mode.RULE);
        var ids=q.options().stream().map(LessonBook.Option::id).toList();
        require(new HashSet<>(ids).size()==ids.size() && ids.stream().allMatch(id->id.matches("[a-zA-Z0-9_-]{1,12}")));
        for(String a:q.answers()){
            require(a.length()<=(expected==LessonBook.Kind.BLANK?100:300));
            if(Boolean.TRUE.equals(kanaOnly))require(a.matches("[ぁ-ゖァ-ヺー]+"));
        }
        switch(type){
            case SINGLE -> require(ids.size()>=3&&ids.size()<=4&&q.answers().size()==1&&ids.contains(q.answers().getFirst()));
            case ORDER,PARTICLE -> {
                require(ids.size()>=2 && ids.size()<=16);
                long count=type==Type.ORDER?ids.size():q.prompt().chars().filter(c->c=='＿').count();
                require(count>0);
                for(String a:q.answers())require(validIds(a,ids,count,type==Type.ORDER));
            }
            default -> require(ids.isEmpty());
        }
        if(type==Type.CONJUGATE||type==Type.TRANSFORM)require(present(base)&&present(target));
        if(type==Type.CONJUGATE)require(present(group)&&group.matches("[123]"));
        if(type==Type.PICTURE)require(present(picture)&&present(alt));
    }
    static boolean validIds(String answer,List<String> ids,long count,boolean order){
        var submitted=Arrays.asList(answer.split(",",-1));
        return submitted.size()==count&&ids.containsAll(submitted)&&(!order||submitted.containsAll(ids));
    }
}
