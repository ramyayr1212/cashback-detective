package com.cashbackdetective;

import java.sql.SQLException;
import java.util.Arrays;
import org.flywaydb.core.api.configuration.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

@org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
@Profile("synthetic-demo")
class DemoDatabaseBoundary {
    @Bean
    FlywayMigrationStrategy demoMigrationStrategy(Environment environment,
            @Value("${server.servlet.session.cookie.secure}") boolean secureCookie) {
        return flyway -> {
            if (!secureCookie || environment.acceptsProfiles(Profiles.of("local"))) {
                throw new IllegalStateException("Synthetic demo requires Secure cookies and cannot run with the local profile");
            }
            check(flyway.getConfiguration());
            flyway.migrate();
        };
    }

    static String schema(Configuration configuration) {
        String[] configured = configuration.getSchemas();
        String schema = configuration.getDefaultSchema();
        if (schema == null && configured.length == 1) {
            schema = configured[0];
        }
        String target = schema;
        if (target == null || !target.matches("demo_[a-z0-9_]{1,50}")
                || Arrays.stream(configured).anyMatch(name -> !target.equals(name))) {
            throw new IllegalStateException("Synthetic demo migrations require an explicit dedicated demo_ schema");
        }
        return target;
    }

    static void check(Configuration configuration) {
        String target = schema(configuration);
        try (var connection = configuration.getDataSource().getConnection();
             var table = connection.prepareStatement("select to_regclass(?) is not null")) {
            table.setString(1, target + ".account");
            try (var result = table.executeQuery()) {
                result.next();
                if (!result.getBoolean(1)) {
                    return;
                }
            }
            // A row from a schema that predates the guest marker counts as an ordinary account.
            try (var statement = connection.createStatement();
                 var result = statement.executeQuery("select exists(select 1 from " + target
                         + ".account a where to_jsonb(a)->>'demo_expires_at' is null)")) {
                result.next();
                if (result.getBoolean(1)) {
                    throw new IllegalStateException("Synthetic demo migrations cannot run in a schema with ordinary accounts");
                }
            }
        } catch (SQLException error) {
            throw new IllegalStateException("Could not validate the synthetic demo database boundary", error);
        }
    }
}
