package com.linguamate.course;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.text.Normalizer;

final class SentenceRules {
    private static String normalize(String text) {
        return Normalizer.normalize(text,Normalizer.Form.NFKC)
            .replaceAll("(?U)[\\s、,]+","").replaceFirst("[。.!?]+$","")
            .replace("私","わたし").replace("下さい","ください");
    }

    static boolean accepts(JsonNode question,String answer) {
        String text=normalize(answer);
        for(var sample:question.path("answers")) {
            String ref=normalize(sample.asText());
            if(text.equals(ref)) return true;
            boolean match=switch(ref) {
                case "ラーメンが食べたいです" ->
                    text.matches("(?:(?:私は|わたしは)、?)?(?:ラーメン|らーめん)[がを](?:食|た)べたいです");
                case "コーヒーを一杯ください" ->
                    text.matches("(?:すみません、?)?コーヒーを(?:[一1]杯|[一1]つ|いっぱい|ひとつ)(?:ください|下さい)");
                case "ここで写真を撮ってもいいですか" ->
                    text.matches("(?:すみません、?)?ここで(?:写真|しゃしん)を(?:撮|と)っても(?:いい|良い)ですか");
                default -> false;
            };
            if(match) return true;
        }
        return false;
    }

    static ObjectNode grade(JsonNode q,String answer) {
        boolean correct=accepts(q,answer);
        String explanation=q.path("rubric").asText();
        if(!correct && normalize(q.path("answers").path(0).asText()).equals("ラーメンが食べたいです")
                && normalize(answer).matches(".*(?:飲|の)みたいです"))
            explanation="「飲みたい」是想喝。想吃拉面要用「食べたい」。";
        return com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode().put("mode","LOCAL").put("correct",correct)
            .put("reference",q.path("answers").path(0).asText()).put("explanation",explanation);
    }
}
