package com.linguamate.course;

import com.fasterxml.jackson.databind.*;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class PoolGraderTest {
    @Test void variants() throws Exception {
        var qs=new ObjectMapper().readTree(Files.readString(Path.of("src/test/resources/phase4-pool.json")));
        String[] valid={"a","ﾌﾟｰﾙ","b,c","いって","およぎたいです。","a,d,c,b,e","コーヒーを飲みたいです。"};
        String[] wrong={"b","プル","c,a","行って","泳ぎたい","b,a,c,d,e"};
        for(int i=0;i<valid.length;i++)assertThat(PoolGrader.grade(qs.get(i),valid[i]).path("correct").asBoolean()).isTrue();
        for(int i=0;i<wrong.length;i++)assertThat(PoolGrader.grade(qs.get(i),wrong[i]).path("correct").asBoolean()).isFalse();
        assertThat(PoolGrader.grade(qs.get(3),"いて").path("correct").asBoolean()).isFalse();
        assertThat(PoolGrader.grade(qs.get(2),"a,c").path("correct").asBoolean()).isTrue();
        assertThat(PoolGrader.grade(qs.get(6),"別の言い方").has("correct")).isFalse();
        assertThatThrownBy(()->PoolGrader.grade(qs.get(5),"a,a,c,d,e")).isInstanceOf(com.linguamate.common.ApiFailure.class);
        assertThatThrownBy(()->PoolGrader.grade(qs.get(2),"a")).isInstanceOf(com.linguamate.common.ApiFailure.class);
    }
}
