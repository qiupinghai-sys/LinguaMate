package com.linguamate.course;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class ReviewApiTest {
    @Test void intervalResetsAndCaps() {
        assertThat(ReviewApi.interval(2,0)).isZero();
        assertThat(java.util.stream.IntStream.rangeClosed(1,6).map(n->ReviewApi.interval(0,n)).toArray())
            .containsExactly(1,3,7,14,30,30);
    }
}
