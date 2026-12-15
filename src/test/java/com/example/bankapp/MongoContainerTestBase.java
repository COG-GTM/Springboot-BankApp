package com.example.bankapp;

import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MongoDBContainer;

/**
 * Starts one MongoDB single-node replica set for the whole test run (multi-document
 * transactions need a replica set) and points Spring Data MongoDB at it.
 */
@ActiveProfiles("test")
public abstract class MongoContainerTestBase {

    static final MongoDBContainer MONGO = new MongoDBContainer("mongo:7");

    static {
        MONGO.start();
    }

    @DynamicPropertySource
    static void mongoProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.mongodb.uri", () -> MONGO.getReplicaSetUrl("bankappdb"));
    }
}
