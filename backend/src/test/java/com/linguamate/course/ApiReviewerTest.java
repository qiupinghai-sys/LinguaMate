package com.linguamate.course;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class ApiReviewerTest {
    @Test void structuredReply() throws Exception {
        var json=new ObjectMapper();
        var stub=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        stub.createContext("/v1/chat/completions",exchange->{
            var body=json.readTree(exchange.getRequestBody());
            if(!body.at("/messages/1/content").asText().contains("お願いします")) {
                exchange.sendResponseHeaders(400,-1);
            } else {
                var reply=json.createObjectNode();
                reply.putArray("choices").addObject().put("finish_reason","stop").putObject("message")
                    .put("content",json.writeValueAsString(new ApiReviewer.Grade("OK","ABSENT","点单自然，未用愿望句。","")));
                byte[] bytes=reply.toString().getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
            exchange.close();
        });
        stub.start();
        try {
            var client=new ApiReviewer(json,"openai","test-only",java.net.URI.create(
                "http://127.0.0.1:"+stub.getAddress().getPort()+"/v1/chat/completions"));
            var q=json.readTree("""
                {"answers":["ラーメンが食べたいです。"],"prompt":"表达想吃拉面","rubric":"使用たいです"}
                """);
            var result=client.review(q,"ラーメンをお願いします。");
            assertThat(result.required("correct").asBoolean()).isTrue();
            assertThat(result.required("targetUsed").asBoolean()).isFalse();
            for(String verdict:new String[]{"UNCERTAIN","GRAMMAR","UNNATURAL","BAD"})
                assertThatThrownBy(()->client.validate(new ApiReviewer.Grade(verdict,"USED","解释",""),"a","b"))
                    .isInstanceOf(IllegalArgumentException.class);
        } finally { stub.stop(0); }
    }
}
