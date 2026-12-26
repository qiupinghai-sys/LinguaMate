package com.linguamate;

import com.linguamate.common.*;
import jakarta.validation.Valid;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.system.*;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = ApiTest.Probe.class, excludeAutoConfiguration = {
    org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration.class,
    org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration.class
})
@Import({ApiTest.Probe.class, ApiConfig.class})
@ExtendWith(OutputCaptureExtension.class)
class ApiTest {
    @Autowired MockMvc http;

    @RestController
    static class Probe {
        record Row(Long id, Instant time) {}

        @GetMapping("/probe")
        PageQuery.Result<Row> getPage(@Valid @ModelAttribute PageQuery query) {
            return query.result(List.of(new Row(Long.MAX_VALUE, Instant.EPOCH)), 1);
        }
        @PostMapping("/probe")
        void fail(@RequestBody Row body) {
            throw new IllegalStateException("private-marker");
        }
        @GetMapping("/limited")
        void limited() {
            throw new ApiFailure(ApiFailure.Code.QUOTA_EXCEEDED, Instant.EPOCH);
        }
    }

    @Test void responseContract() throws Exception {
        http.perform(get("/probe")).andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].id").isString())
            .andExpect(jsonPath("$.items[0].id").value("9223372036854775807"))
            .andExpect(jsonPath("$.items[0].time").value("1970-01-01T00:00:00Z"))
            .andExpect(jsonPath("$.page").value(1)).andExpect(jsonPath("$.size").value(20))
            .andExpect(jsonPath("$.total").isNumber());
        http.perform(get("/probe?page=0&size=51")).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.fields.length()").value(2));
        http.perform(get("/limited")).andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.retryAt").exists());
        http.perform(get("/missing")).andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test void privateDataStaysOutOfErrorsAndLogs(CapturedOutput output) throws Exception {
        http.perform(post("/probe").contentType("application/json").content("{\"password\":\"private-marker\"}"))
            .andExpect(status().isBadRequest());
        var result = http.perform(post("/probe?token=private-marker").header("Authorization","private-marker")
                .contentType("application/json").content("{}"))
            .andExpect(status().isInternalServerError()).andExpect(header().string("Cache-Control","no-store"))
            .andExpect(jsonPath("$.code").value("INTERNAL_ERROR")).andReturn();
        var id = result.getResponse().getHeader("X-Request-Id");
        assertThat(id).isNotBlank();
        assertThat(result.getResponse().getContentAsString()).contains(id).doesNotContain("private-marker");
        assertThat(output.getAll()).contains(id).doesNotContain("private-marker");
    }
}
