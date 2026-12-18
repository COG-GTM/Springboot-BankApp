package com.example.bankapp.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.SpringVersion;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerRequest;

/**
 * Regression test for CVE-2024-38816: path traversal in Spring Framework functional
 * web frameworks (RouterFunctions.resources) when serving static resources from a
 * FileSystemResource location. Fixed in Spring Framework 6.1.13.
 */
class Cve202438816PathTraversalTest {

    private static final String SECRET = "TOP-SECRET-OUTSIDE-STATIC-ROOT";

    @TempDir
    Path tempDir;

    private Function<ServerRequest, Optional<Resource>> lookup;

    @BeforeEach
    void setUp() throws IOException {
        Path staticRoot = Files.createDirectories(tempDir.resolve("static"));
        Files.writeString(staticRoot.resolve("public.txt"), "public", StandardCharsets.UTF_8);
        Files.writeString(tempDir.resolve("secret.txt"), SECRET, StandardCharsets.UTF_8);
        lookup = RouterFunctions.resourceLookupFunction("/static/**",
                new FileSystemResource(staticRoot.toString() + "/"));
    }

    @Test
    void springFrameworkIsPatchedVersion() {
        String version = SpringVersion.getVersion();
        assertThat(version).as("Spring Framework version on classpath").isNotNull();
        assertThat(compare(version, "6.1.13"))
                .as("Spring Framework %s must be >= 6.1.13 (CVE-2024-38816)", version)
                .isGreaterThanOrEqualTo(0);
    }

    @Test
    void servesFilesInsideStaticRoot() {
        assertThat(lookup.apply(request("/static/public.txt"))).isPresent();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/static/../secret.txt",
            "/static/%2e%2e/secret.txt",
            "/static/%2E%2E%2Fsecret.txt",
            "/static/..%2fsecret.txt",
            "/static/%252e%252e%252fsecret.txt",
            "/static/..%5csecret.txt",
            "/static/%5c..%5csecret.txt",
            "/static//../secret.txt",
            "/static/./../secret.txt"
    })
    void rejectsPathTraversalOutsideStaticRoot(String path) throws IOException {
        Optional<Resource> resource = lookup.apply(request(path));
        if (resource.isPresent() && resource.get().exists() && resource.get().isReadable()) {
            String body = resource.get().getContentAsString(StandardCharsets.UTF_8);
            assertThat(body).as("traversal payload %s leaked file outside static root", path)
                    .doesNotContain(SECRET);
        }
    }

    private static ServerRequest request(String uri) {
        MockHttpServletRequest servletRequest = new MockHttpServletRequest("GET", uri);
        return ServerRequest.create(servletRequest, List.of(new StringHttpMessageConverter()));
    }

    private static int compare(String actual, String minimum) {
        String[] a = actual.split("[.-]");
        String[] m = minimum.split("[.-]");
        for (int i = 0; i < m.length; i++) {
            int av = i < a.length ? Integer.parseInt(a[i].replaceAll("\\D.*", "")) : 0;
            int diff = Integer.compare(av, Integer.parseInt(m[i]));
            if (diff != 0) {
                return diff;
            }
        }
        return 0;
    }
}
