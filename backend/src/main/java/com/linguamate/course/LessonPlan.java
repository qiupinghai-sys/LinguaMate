package com.linguamate.course;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import java.util.function.Function;

public record LessonPlan(
        @NotBlank @Size(max=40) String series, @Positive int lessonNo,
        @NotEmpty List<@NotNull @Valid Point> points,
        @NotNull List<@NotNull @Valid Word> words,
        @NotNull List<@NotNull @Valid Asset> assets,
        @NotNull List<@NotNull @Valid Task> tasks,
        @NotNull List<@NotEmpty List<@NotBlank String>> links) {
    public enum Tier { CORE, SUPPORT }
    public enum Skill { LISTENING, SPEAKING }
    public record Point(@NotBlank String code,@NotBlank @Size(max=160) String title,
                        @NotNull Tier tier,@Min(1) @Max(3) int difficulty,
                        @NotBlank String goal,@NotBlank String explanation) {}
    public record Word(@NotBlank String code,@NotBlank @Size(max=128) String spelling,
                       @NotBlank @Size(max=128) String reading,@NotBlank @Size(max=64) String sense,
                       @NotBlank String meaning) {}
    public record Asset(@NotBlank String code,@NotBlank String mime,
                        @NotBlank @Size(max=255) String source,@NotBlank @Size(max=255) String license,
                        @NotBlank @Size(max=1398104) String base64) {
        byte[] bytes(){
            byte[] bytes=Base64.getDecoder().decode(base64);
            if(bytes.length<16 || bytes.length>1048576 || !Base64.getEncoder().encodeToString(bytes).equals(base64))
                throw new IllegalArgumentException("Invalid media size or encoding: "+code);
            String head=HexFormat.of().formatHex(bytes,0,12);
            boolean valid=switch(mime){
                case "audio/wav" -> head.startsWith("52494646") && head.endsWith("57415645");
                case "audio/mpeg" -> head.startsWith("494433") || head.matches("ff[ef].*");
                case "image/png" -> head.startsWith("89504e470d0a1a0a");
                case "image/jpeg" -> head.startsWith("ffd8ff");
                default -> false;
            };
            if(!valid)throw new IllegalArgumentException("Invalid media header: "+code);
            return bytes;
        }
    }
    public record Task(@NotBlank String code,@NotBlank String point,@NotNull Skill skill,
                       @NotBlank @Size(max=500) String prompt,String asset,
                       @NotEmpty List<@NotBlank @Size(max=300) String> accepted) {}
    // Separate transport records keep private answers and media out of course responses.
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record Cue(String code,String point,Skill skill,String prompt,String asset) {}
    public record View(String series,int lessonNo,List<Point> points,List<Word> words,
                       List<Cue> tasks,List<List<String>> links) {}
    private static <T> Map<String,T> index(List<T> values,Function<T,String> code) {
        Map<String,T> result=new LinkedHashMap<>();
        for(T value:values){
            String key=code.apply(value);
            if(!key.matches("[A-Za-z0-9_-]{1,64}") || result.put(key,value)!=null)
                throw new IllegalArgumentException("Invalid or duplicate plan key: "+key);
        }
        return result;
    }
    void check(int count){
        var units=index(points,Point::code).keySet();
        index(words,Word::code);
        index(tasks,Task::code);
        var media=index(assets,Asset::code);
        assets.forEach(Asset::bytes);
        if(links.size()!=count)throw new IllegalArgumentException("Expected links for every written exercise");
        for(var group:links)
            if(!units.containsAll(group)||new HashSet<>(group).size()!=group.size())
                throw new IllegalArgumentException("Invalid exercise links: "+group);
        for(Task task:tasks){
            if(!units.contains(task.point) || (task.asset!=null && !media.containsKey(task.asset)))
                throw new IllegalArgumentException("Missing reference for "+task.code);
            if(task.skill==Skill.LISTENING && (task.asset==null||!media.get(task.asset).mime.startsWith("audio/")))
                throw new IllegalArgumentException("Listening requires audio: "+task.code);
        }
    }
}
