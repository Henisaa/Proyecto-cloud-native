package com.rutaexpress.audit.repositorio;

import com.rutaexpress.audit.dominio.ProcessedMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ProcessedMessageRepositorio extends JpaRepository<ProcessedMessage, String> {
}
