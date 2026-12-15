package com.example.bankapp.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.lang.module.ModuleDescriptor.Version;
import java.net.URI;
import java.util.jar.JarFile;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootVersion;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.SpringVersion;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.DispatcherServlet;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CveRemediationRegressionTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void springFrameworkIsPatchedForCve202438816() {
		Version fixed = Version.parse("6.1.13");
		assertThat(Version.parse(SpringVersion.getVersion())).isGreaterThanOrEqualTo(fixed);
		assertThat(Version.parse(DispatcherServlet.class.getPackage().getImplementationVersion()))
				.isGreaterThanOrEqualTo(fixed);
	}

	@Test
	void springBootIsAtLeast334() {
		assertThat(Version.parse(SpringBootVersion.getVersion())).isGreaterThanOrEqualTo(Version.parse("3.3.4"));
	}

	@Test
	void commonsLang3IsPatchedForCve202548924() throws Exception {
		assertThat(managedVersion("commons-lang3")).isGreaterThanOrEqualTo(Version.parse("3.18.0"));
	}

	@Test
	void commonsIoIsPatchedForCve202447554() throws Exception {
		assertThat(managedVersion("commons-io")).isGreaterThanOrEqualTo(Version.parse("2.14.0"));
	}

	private static Version managedVersion(String artifactId) throws Exception {
		try (JarFile jar = new JarFile("target/cve-pinned/" + artifactId + ".jar")) {
			return Version.parse(jar.getManifest().getMainAttributes().getValue("Implementation-Version"));
		}
	}

	@Test
	@WithMockUser
	void staticResourcePathTraversalIsRejected() throws Exception {
		mockMvc.perform(get(URI.create("/images/..%2f..%2fapplication.properties"))).andExpect(status().is4xxClientError());
		mockMvc.perform(get(URI.create("/images/%2e%2e/%2e%2e/application.properties"))).andExpect(status().is4xxClientError());
		mockMvc.perform(get("/images/wells-fargo-logo.png")).andExpect(status().isOk());
	}
}
