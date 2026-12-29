package com.example.Jark;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import com.example.Jark.testutil.RequiresDocker;

/**
 * Smoke test: the Spring context loads against the test profile. The test
 * profile points the datasource at a Testcontainers PostgreSQL
 * ({@code jdbc:tc:postgresql:16} in {@code application-test.yml}), so this
 * test is skipped — not failed — on a machine without Docker.
 */
@RequiresDocker
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class JarkApplicationTests {

	@Test
	void contextLoads() {
	}

}
