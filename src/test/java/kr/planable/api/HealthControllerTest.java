package kr.planable.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class HealthControllerTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    void health_는_봉투와_상태를_돌려준다() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.error").value(nullValue()))
                .andExpect(jsonPath("$.data.status").value("ok"))
                .andExpect(jsonPath("$.data.ai_available").isBoolean())
                .andExpect(jsonPath("$.data.data_version").value("2026-12-16"))
                .andExpect(jsonPath("$.meta.engine_version").value("2.1.0"))
                .andExpect(jsonPath("$.meta.data_version").value("2026-12-16"))
                .andExpect(jsonPath("$.meta.input_hash").value(nullValue()))
                .andExpect(jsonPath("$.meta.llm_used").value(false))
                .andExpect(jsonPath("$.meta.elapsed_ms").isNumber());
    }
}
