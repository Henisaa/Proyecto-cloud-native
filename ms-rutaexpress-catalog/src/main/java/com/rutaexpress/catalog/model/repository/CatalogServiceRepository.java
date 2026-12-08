package com.rutaexpress.catalog.model.repository;

import com.rutaexpress.catalog.model.entity.CatalogService;
import com.rutaexpress.catalog.model.enums.ServiceCategory;
import com.rutaexpress.catalog.model.enums.ServiceStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CatalogServiceRepository extends JpaRepository<CatalogService, Long> {

    Optional<CatalogService> findByCode(String code);

    boolean existsByCode(String code);

    List<CatalogService> findByActive(boolean active);

    List<CatalogService> findByStatus(ServiceStatus status);

    List<CatalogService> findByCategory(ServiceCategory category);

    @Query("""
        SELECT DISTINCT s FROM CatalogService s
        LEFT JOIN FETCH s.capacities c
        WHERE s.id = :id
    """)
    Optional<CatalogService> findByIdWithDetails(@Param("id") Long id);

    @Query("""
        SELECT DISTINCT s FROM CatalogService s
        LEFT JOIN FETCH s.capacities c
        WHERE (:category IS NULL OR s.category = :category)
          AND (:status IS NULL OR s.status = :status)
          AND (:active IS NULL OR s.active = :active)
    """)
    List<CatalogService> searchServices(
        @Param("category") ServiceCategory category,
        @Param("status") ServiceStatus status,
        @Param("active") Boolean active
    );
}
