package com.linguamate;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;

// Reject an accidental dev/prod URL before the test context can run Flyway.
public final class TestDatabaseGuard implements ApplicationContextInitializer<ConfigurableApplicationContext> {
    @Override
    public void initialize(ConfigurableApplicationContext context) {
        var env = context.getEnvironment();
        var url = env.getRequiredProperty("spring.datasource.url");
        if (!url.matches("jdbc:mysql://[^/?#]+/linguamate_test([?].*)?")
                || env.containsProperty("spring.flyway.url")) {
            throw new IllegalStateException("Integration tests require a dedicated linguamate_test schema");
        }
    }
}
