package com.example.bankapp.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankapp.repository.AccountRepository;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.apache.catalina.util.ServerInfo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

/**
 * CVE-2025-48988: Tomcat before 10.1.42 does not limit the number of parts in a
 * multipart request, so an unauthenticated client can make the server buffer
 * thousands of parts.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class TomcatMultipartPartCountDosTest {

    private static final int PART_COUNT = 5000;

    @LocalServerPort
    private int port;

    @Autowired
    private AccountRepository accountRepository;

    @Test
    void embeddedTomcatIncludesMultipartPartLimits() {
        String[] version = ServerInfo.getServerNumber().split("\\.");
        assertThat(Integer.parseInt(version[0])).isEqualTo(10);
        assertThat(Integer.parseInt(version[1])).isEqualTo(1);
        assertThat(Integer.parseInt(version[2]))
                .as("tomcat-embed-core %s must be >= 10.1.42 (CVE-2025-48988)", ServerInfo.getServerNumber())
                .isGreaterThanOrEqualTo(42);
    }

    @Test
    void unauthenticatedMultipartRequestWithFewPartsIsProcessed() throws Exception {
        postMultipartRegistration("multipartcontrol", 0);

        assertThat(accountRepository.findByUsername("multipartcontrol")).isPresent();
    }

    @Test
    void unauthenticatedMultipartRequestWithManyPartsIsNotProcessed() throws Exception {
        postMultipartRegistration("multipartflood", PART_COUNT);

        assertThat(accountRepository.findByUsername("multipartflood")).isEmpty();
    }

    private void postMultipartRegistration(String username, int extraParts) throws Exception {
        String boundary = "----cve202548988";
        StringBuilder body = new StringBuilder()
                .append(part(boundary, "username", username))
                .append(part(boundary, "password", "Synthetic#123"));
        for (int i = 0; i < extraParts; i++) {
            body.append(part(boundary, "f" + i, "x"));
        }
        body.append("--").append(boundary).append("--\r\n");

        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/register"))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();
        HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding());
    }

    private static String part(String boundary, String name, String value) {
        return "--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n";
    }
}
