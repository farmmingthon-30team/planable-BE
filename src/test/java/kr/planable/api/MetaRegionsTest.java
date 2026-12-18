package kr.planable.api;

import kr.planable.api.meta.RegionRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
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
class MetaRegionsTest {

    @Autowired
    MockMvc mockMvc;

    /** regions 표가 비어 있는 상황을 확실히 만들기 위해 리포지토리만 바꿔 끼운다. */
    @MockitoBean
    RegionRepository regionRepository;

    @Test
    void regions_표가_비면_빈_목록과_REGION_DATA_EMPTY_경고를_준다() throws Exception {
        given(regionRepository.findSidoList()).willReturn(List.of());
        given(regionRepository.findAllByOrderBySigunguCodeAsc()).willReturn(List.of());
        given(regionRepository.findBySidoOrderBySigunguCodeAsc(anyString())).willReturn(List.of());

        mockMvc.perform(get("/api/meta/regions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.sido_list", hasSize(0)))
                .andExpect(jsonPath("$.data.regions", hasSize(0)))
                .andExpect(jsonPath("$.warnings[0].code").value("REGION_DATA_EMPTY"))
                .andExpect(jsonPath("$.warnings[0].message").value("지역 자료를 아직 넣지 않았어요"));
    }
}
