package com.energy.session.model;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import java.time.LocalDateTime;
import org.springframework.stereotype.Repository;

@Repository
public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
    @Modifying
    @Query("DELETE FROM AuditLog a WHERE a.createdAt < ?1")
    int deleteCreatedBefore(LocalDateTime cutoff);
}
