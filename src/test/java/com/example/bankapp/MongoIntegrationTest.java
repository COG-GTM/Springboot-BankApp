package com.example.bankapp;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Base class for tests that need a real MongoDB. One single-node replica set container is shared
 * by every test class (so cached Spring contexts stay valid) and is removed by Testcontainers when
 * the JVM exits. A replica set is required for the multi-document transactions used by transfers.
 */
@SpringBootTest
@ActiveProfiles("test")
public abstract class MongoIntegrationTest {

    protected static final MongoDBContainer MONGO = new MongoDBContainer(DockerImageName.parse("mongo:7.0"));

    static {
        MONGO.start();
    }

    @DynamicPropertySource
    static void mongoProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.mongodb.uri", () -> MONGO.getReplicaSetUrl("bankappdb"));
    }
}
