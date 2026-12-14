package com.example.bankapp;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.core.SpringVersion;

class DependencyVersionTest {

	@Test
	void springFrameworkIsPatchedForCve202438816() {
		assertThat(SpringVersion.getVersion()).isEqualTo("6.1.13");
	}
}
