package com.example.bankapp;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.module.ModuleDescriptor.Version;

import org.junit.jupiter.api.Test;
import org.springframework.core.SpringVersion;
import org.springframework.web.servlet.DispatcherServlet;

class DependencyVersionTest {

	private static final Version CVE_2024_38816_FIXED = Version.parse("6.1.13");

	@Test
	void springFrameworkIsPatchedForCve202438816() {
		String webMvcVersion = DispatcherServlet.class.getPackage().getImplementationVersion();
		assertThat(Version.parse(SpringVersion.getVersion())).isGreaterThanOrEqualTo(CVE_2024_38816_FIXED);
		assertThat(Version.parse(webMvcVersion)).isGreaterThanOrEqualTo(CVE_2024_38816_FIXED);
	}
}
