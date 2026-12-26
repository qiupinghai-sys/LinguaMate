package com.linguamate.common;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.*;
import java.util.TimeZone;

@Configuration
public class ApiConfig {
    @Bean
    Jackson2ObjectMapperBuilderCustomizer jsonContract() {
        return builder -> builder
            .timeZone(TimeZone.getTimeZone("UTC"))
            .serializerByType(Long.class, ToStringSerializer.instance)
            .featuresToEnable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }
}
