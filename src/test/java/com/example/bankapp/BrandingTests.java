package com.example.bankapp;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BrandingTests {
    @Autowired MockMvc mvc;
    @Test
    void publicAuthenticationPagesAndAssetsRenderWithoutAuthentication() throws Exception {
        for (String page : new String[]{"/login", "/register"}) {
            mvc.perform(get(page)).andExpect(status().isOk())
                .andExpect(content().string(containsString("/images/bny-logo.svg")))
                .andExpect(content().string(not(containsString("Wells Fargo"))));
        }
        for (String asset : new String[]{"/images/bny-logo.svg", "/styles.css", "/app.js"}) {
            mvc.perform(get(asset)).andExpect(status().isOk());
        }
        mvc.perform(get("/dashboard")).andExpect(status().is3xxRedirection());
    }
}
