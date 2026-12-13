package com.dukaanai;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.web.servlet.MockMvc;
import com.dukaanai.common.ApiInfoController;

@WebMvcTest(ApiInfoController.class)
class DukaanAiApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void apiRootReturnsApplicationInfo() throws Exception {
        mockMvc.perform(get("/api/v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.application").value("DukaanAI"))
                .andExpect(jsonPath("$.apiVersion").value("v1"));
    }
}
