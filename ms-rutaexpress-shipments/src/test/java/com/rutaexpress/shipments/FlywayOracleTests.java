package com.rutaexpress.shipments;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.oracle.OracleContainer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Las migraciones de shipments se prueban sobre Oracle real (no H2). Se activan con RUN_DOCKER_TESTS=true
 * (job de integración del CI). Regla: nunca editar una migración ya publicada.
 */
@Testcontainers
@EnabledIfEnvironmentVariable(named = "RUN_DOCKER_TESTS", matches = "true")
class FlywayOracleTests {

    @Container
    static final OracleContainer oracle = new OracleContainer("gvenzl/oracle-free:23-slim");

    @Test
    void aplicaTodasLasMigracionesSobreUnaBaseVacia() {
        Flyway flyway = configuracion().load();
        flyway.clean();

        MigrateResult resultado = flyway.migrate();

        assertThat(resultado.success).isTrue();
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("5");
    }

    @Test
    void aplicaV3V4YV5SobreUnaBaseQueYaTeniaLaV2Original() {
        configuracion().load().clean();
        configuracion().target("2").load().migrate();

        Flyway completo = configuracion().load();
        MigrateResult resultado = completo.migrate();

        assertThat(resultado.success).isTrue();
        assertThat(resultado.migrationsExecuted).isEqualTo(3);
        assertThat(completo.info().current().getVersion().getVersion()).isEqualTo("5");
    }

    private FluentConfiguration configuracion() {
        return Flyway.configure()
                .dataSource(oracle.getJdbcUrl(), oracle.getUsername(), oracle.getPassword())
                .locations("classpath:db/migration")
                .cleanDisabled(false);
    }
}
