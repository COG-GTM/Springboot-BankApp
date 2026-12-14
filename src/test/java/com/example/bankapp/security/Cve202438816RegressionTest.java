package com.example.bankapp.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.SpringVersion;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.util.StreamUtils;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Cve202438816RegressionTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void springFrameworkIsPatchedForCve202438816() {
        String version = SpringVersion.getVersion();
        String[] parts = version.split("[.-]");
        int major = Integer.parseInt(parts[0]);
        int minor = Integer.parseInt(parts[1]);
        int patch = Integer.parseInt(parts[2]);

        boolean patched = major > 6
                || (major == 6 && minor > 1)
                || (major == 6 && minor == 1 && patch >= 13);
        assertThat(patched)
                .as("Spring Framework %s is vulnerable to CVE-2024-38816 (fixed in 6.1.13)", version)
                .isTrue();
    }

    @ParameterizedTest
    @WithMockUser
    @ValueSource(strings = {
            "/images/..%2f..%2fapplication.properties",
            "/images/%2e%2e/%2e%2e/application.properties",
            "/images/..%5c..%5capplication.properties",
            "/images/%252e%252e/%252e%252e/application.properties"
    })
    void staticResourcePathTraversalIsRejected(String path) throws Exception {
        String secretLine = StreamUtils.copyToString(
                new ClassPathResource("application.properties").getInputStream(), StandardCharsets.UTF_8)
                .lines().filter(l -> l.startsWith("spring.datasource.url")).findFirst().orElseThrow();

        mockMvc.perform(get(new URI(path)))
                .andExpect(status().is4xxClientError())
                .andExpect(content().string(not(containsString(secretLine))));
    }
}
