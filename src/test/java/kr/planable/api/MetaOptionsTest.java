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
class MetaOptionsTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    void options_는_선택지와_생활영역을_순서대로_준다() throws Exception {
        mockMvc.perform(get("/api/meta/options"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.age_groups", hasSize(4)))
                .andExpect(jsonPath("$.data.age_groups[0].code").value("child"))
                .andExpect(jsonPath("$.data.disability_types", hasSize(10)))
                .andExpect(jsonPath("$.data.disability_types[1].code").value("brain_lesion"))
                .andExpect(jsonPath("$.data.severities[2].label").value("잘 모르겠어요"))
                .andExpect(jsonPath("$.data.domains", hasSize(8)))
                .andExpect(jsonPath("$.data.domains[0].code").value("physical_health"))
                .andExpect(jsonPath("$.data.domains[0].sort_order").value(1))
                .andExpect(jsonPath("$.data.domains[7].code").value("mobility"))
                .andExpect(jsonPath("$.data.domains[0].engine_axis").doesNotExist());
    }
}
