package com.linguamate.course;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SentenceRulesTest {
    @Test void variants() {
        var q=new ObjectMapper().createObjectNode();
        q.putArray("answers").add("ラーメンが食べたいです。");
        assertTrue(SentenceRules.accepts(q," ﾗｰﾒﾝ をたべたいです！"));
        assertFalse(SentenceRules.accepts(q,"ラーメンを飲みたいです"));
        q.putArray("answers").add("コーヒーを一杯ください。");
        assertTrue(SentenceRules.accepts(q,"コーヒーを１つ下さい"));
        assertFalse(SentenceRules.accepts(q,"コーヒーを二杯ください"));
        q.putArray("answers").add("ここで写真を撮ってもいいですか。");
        assertTrue(SentenceRules.accepts(q,"ここでしゃしんをとってもいいですか？"));
        assertFalse(SentenceRules.accepts(q,"ここで写真を撮てもいいですか"));
    }
}
