package com.linguamate.course;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.linguamate.common.ApiFailure;
import java.text.Normalizer;
import java.util.*;

final class PoolGrader {
    private static String normalize(JsonNode spec,String value){
        String rule=spec.path("normalize").asText("EXACT");
        String text=value.strip();
        if(!rule.equals("EXACT"))text=Normalizer.normalize(text,Normalizer.Form.NFKC);
        return rule.equals("PUNCT")?text.replaceFirst("[。.!?]+$",""):text;
    }

    static ObjectNode grade(JsonNode q,String answer){
        var spec=q.path("spec");
        String type=spec.path("type").asText();
        Map<String,String> labels=new LinkedHashMap<>();
        for(var o:q.path("options"))labels.put(o.get("id").asText(),o.get("text").asText());
        boolean order=type.equals("ORDER");
        if(order||type.equals("PARTICLE")){
            long count=order?labels.size():q.get("prompt").asText().chars().filter(c->c=='＿').count();
            if(!ExerciseSpec.validIds(answer,List.copyOf(labels.keySet()),count,order))
                throw new ApiFailure(ApiFailure.Code.VALIDATION_ERROR);
        }
        String text=normalize(spec,answer);
        boolean match=false;
        for(var key:q.get("answers")){
            if(labels.isEmpty()?normalize(spec,key.asText()).equals(text):key.asText().equals(answer))match=true;
        }
        if(spec.path("kanaOnly").asBoolean()&&!text.matches("[ぁ-ゖァ-ヺー]+"))match=false;
        String ref=q.path("answers").get(0).asText();
        if(!labels.isEmpty())ref=String.join(order?"":"・",Arrays.stream(ref.split(",")).map(labels::get).toList());
        var feedback=JsonNodeFactory.instance.objectNode().put("reference",ref).put("explanation",q.path("explanation").asText());
        if(!match&&type.equals("PICTURE"))return feedback.put("mode","REVIEW");
        return feedback.put("correct",match);
    }
}
