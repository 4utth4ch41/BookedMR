package com.bookedmr.backend.audit.repository;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import com.bookedmr.backend.audit.entity.AuditLog;

import jakarta.persistence.EntityManager;

class AuditLogAppenderTests {

    private final EntityManager entityManager = mock(EntityManager.class);
    private final AuditLogAppender appender = new AuditLogAppenderImpl(entityManager);

    @Test
    void persistsNewEntryWithoutMerging() {
        AuditLog entry = mock(AuditLog.class);
        when(entry.getId()).thenReturn(null);

        appender.append(entry);

        verify(entityManager).persist(entry);
        verifyNoMoreInteractions(entityManager);
    }

    @Test
    void rejectsExistingEntryBeforePersistence() {
        AuditLog entry = mock(AuditLog.class);
        when(entry.getId()).thenReturn(1L);

        assertThrows(IllegalArgumentException.class, () -> appender.append(entry));
        verifyNoInteractions(entityManager);
    }
}
