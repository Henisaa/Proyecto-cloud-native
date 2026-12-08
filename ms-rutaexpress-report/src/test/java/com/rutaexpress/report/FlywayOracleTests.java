package com.rutaexpress.report;

import com.rutaexpress.report.dominio.SnapshotEnvio;
import org.flywaydb.core.Flyway;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.oracle.OracleContainer;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@EnabledIfEnvironmentVariable(named = "RUN_DOCKER_TESTS", matches = "true")
class FlywayOracleTests {

    @Container
    static final OracleContainer oracle = new OracleContainer("gvenzl/oracle-free:23-slim");

    @Test
    @DisplayName("migracion Oracle valida el modelo Hibernate y conserva minutos decimales")
    void migracionOracleValidaElModeloHibernateYConservaMinutosDecimales() {
        Flyway flyway = Flyway.configure()
                .dataSource(oracle.getJdbcUrl(), oracle.getUsername(), oracle.getPassword())
                .locations("classpath:db/migration")
                .load();
        assertThat(flyway.migrate().success).isTrue();

        Configuration configuration = new Configuration()
                .addAnnotatedClass(SnapshotEnvio.class)
                .setProperty("hibernate.connection.url", oracle.getJdbcUrl())
                .setProperty("hibernate.connection.username", oracle.getUsername())
                .setProperty("hibernate.connection.password", oracle.getPassword())
                .setProperty("hibernate.hbm2ddl.auto", "validate");

        try (SessionFactory factory = configuration.buildSessionFactory();
             Session session = factory.openSession()) {
            Transaction tx = session.beginTransaction();
            SnapshotEnvio entity = new SnapshotEnvio(
                    "oracle-ci",
                    "EXPRESS",
                    "ENTREGADO",
                    OffsetDateTime.now(),
                    null,
                    new BigDecimal("12.50"),
                    OffsetDateTime.now(),
                    null
            );
            session.persist(entity);
            tx.commit();
            session.clear();
            SnapshotEnvio stored = session.find(SnapshotEnvio.class, "oracle-ci");
            assertThat(stored.getLeadTimeMinutes()).isEqualByComparingTo("12.50");
        }
    }
}
