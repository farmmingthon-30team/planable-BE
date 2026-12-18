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
class MetaServicesTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    void services_는_품목_15개를_eff_없이_준다() throws Exception {
        mockMvc.perform(get("/api/meta/services"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.services", hasSize(15)))
                .andExpect(jsonPath("$.data.services[?(@.code == 'counseling')].domain", contains("mental_health")))
                .andExpect(jsonPath("$.data.services[0].eff").doesNotExist());
    }
}
