package com.rutaexpress.catalog;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.oracle.OracleContainer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Las migraciones de catalog se prueban sobre Oracle real (no H2). Se activan con RUN_DOCKER_TESTS=true
 * (job de integración del CI). Regla: nunca editar una migración ya publicada.
 */
@Testcontainers
@EnabledIfEnvironmentVariable(named = "RUN_DOCKER_TESTS", matches = "true")
class FlywayOracleTests {

    @Container
    static final OracleContainer oracle = new OracleContainer("gvenzl/oracle-free:23-slim");

    @Test
    @DisplayName("aplica todas las migraciones sobre una base vacia")
    void aplicaTodasLasMigracionesSobreUnaBaseVacia() {
        Flyway flyway = configuracion().load();
        flyway.clean();

        MigrateResult resultado = flyway.migrate();

        assertThat(resultado.success).isTrue();
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("4");
    }

    @Test
    @DisplayName("aplica V3 y V4 sobre una base que ya tenia la V2")
    void aplicaV3YV4SobreUnaBaseQueYaTeniaLaV2() {
        configuracion().load().clean();
        configuracion().target("2").load().migrate();

        Flyway completo = configuracion().load();
        MigrateResult resultado = completo.migrate();

        assertThat(resultado.success).isTrue();
        assertThat(resultado.migrationsExecuted).isEqualTo(2);
    }

    private FluentConfiguration configuracion() {
        return Flyway.configure()
            .dataSource(oracle.getJdbcUrl(), oracle.getUsername(), oracle.getPassword())
            .locations("classpath:db/migration")
            .cleanDisabled(false);
    }
}
