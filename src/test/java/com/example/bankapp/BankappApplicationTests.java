package com.example.bankapp;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers
class BankappApplicationTests extends MongoContainerTestBase {

	@Test
	void contextLoads() {
	}

}
