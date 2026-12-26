package de.wochenplan;

import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ProfileConfigurationTest {
    @Configuration(proxyBeanMethods = false)
    static class TestConfiguration {
    }

    @Test
    void devAndPrdReadOnlyTheirOwnDatabaseSettings() {
        assertProfile("DEV", "dev-db", "dev_data", "dev_user", "dev_password");
        assertProfile("PRD", "prd-db", "prd_data", "prd_user", "prd_password");
    }

    private void assertProfile(String profile, String host, String database, String user, String password) {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(TestConfiguration.class)
                .web(WebApplicationType.NONE)
                .profiles(profile)
                .run("--DEV_DB_HOST=dev-db", "--DEV_DB_NAME=dev_data", "--DEV_DB_USER=dev_user",
                        "--DEV_DB_PASSWORD=dev_password", "--PRD_DB_HOST=prd-db", "--PRD_DB_NAME=prd_data",
                        "--PRD_DB_USER=prd_user", "--PRD_DB_PASSWORD=prd_password")) {
            assertEquals("jdbc:postgresql://" + host + ":5432/" + database,
                    context.getEnvironment().getProperty("spring.datasource.url"));
            assertEquals(user, context.getEnvironment().getProperty("spring.datasource.username"));
            assertEquals(password, context.getEnvironment().getProperty("spring.datasource.password"));
        }
    }
}
