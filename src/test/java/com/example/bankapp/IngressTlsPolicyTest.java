package com.example.bankapp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/** Guards the post-quantum TLS profile of the public ingress (NSA PP-26-4956 / CNSA 2.0). */
class IngressTlsPolicyTest {

	private static final Path INGRESS = Path.of("kubernetes/bankapp-ingress.yml");
	private static final Path CONTROLLER_VALUES = Path.of("kubernetes/ingress-nginx-tls-values.yaml");

	@SuppressWarnings("unchecked")
	private static Map<String, Object> load(Path file) throws IOException {
		try (Reader reader = Files.newBufferedReader(file)) {
			return new Yaml().load(reader);
		}
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> child(Map<String, Object> parent, String key) {
		return (Map<String, Object>) parent.get(key);
	}

	@Test
	void ingressRequestsEcdsaP384CertificateKey() throws IOException {
		Map<String, Object> annotations = child(child(load(INGRESS), "metadata"), "annotations");

		assertEquals("ECDSA", annotations.get("cert-manager.io/private-key-algorithm"));
		assertEquals("384", annotations.get("cert-manager.io/private-key-size"));
		assertEquals("Always", annotations.get("cert-manager.io/private-key-rotation-policy"));
		assertEquals("true", annotations.get("nginx.ingress.kubernetes.io/ssl-redirect"));
	}

	@Test
	void controllerServesOnlyTls13WithPostQuantumKeyExchange() throws IOException {
		Map<String, Object> config = child(child(load(CONTROLLER_VALUES), "controller"), "config");

		assertEquals("TLSv1.3", config.get("ssl-protocols"));

		String[] tuples = ((String) config.get("ssl-ecdh-curve")).split("/");
		assertEquals(2, tuples.length, "hybrids and classical P-384 must be separate preference tuples");
		List<String> hybrids = Arrays.asList(tuples[0].split(":"));
		assertEquals("SecP384r1MLKEM1024", hybrids.get(0), "CNSA 2.0 hybrid ML-KEM-1024 group must be preferred");
		assertTrue(hybrids.stream().allMatch(g -> g.contains("MLKEM")), "first tuple must be ML-KEM hybrids only, got " + hybrids);
		assertEquals("secp384r1", tuples[1], "only P-384 is allowed as the classical fallback");

		assertEquals("ssl_conf_command Ciphersuites TLS_AES_256_GCM_SHA384;", config.get("http-snippet"));
		assertTrue(Arrays.stream(((String) config.get("ssl-ciphers")).split(":"))
				.allMatch(c -> c.startsWith("ECDHE-") && c.endsWith("AES256-GCM-SHA384")));
	}
}
