package com.bookedmr.backend.auth.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import com.bookedmr.backend.audit.enums.AuditOutcome;

import com.bookedmr.backend.user.entity.User;

class MailDeliveryTests {
    @Test
    void noProviderBlocksIssuance() {
        var delivery = new MailDelivery(Optional.empty(), null, null);
        assertThrows(AuthFailure.class, delivery::requireConfigured);
    }

    @Test
    void deliversOnlyAfterCommit() {
        AtomicInteger calls = new AtomicInteger();
        AuthMail provider = (purpose, address, token) -> calls.incrementAndGet();
        var delivery = new MailDelivery(Optional.of(provider), null, null);
        TransactionSynchronizationManager.initSynchronization();
        try {
            delivery.send(AuthMail.Purpose.ACTIVATION, mock(User.class), UUID.randomUUID().toString());
            assertEquals(0, calls.get());
            TransactionSynchronizationManager.getSynchronizations().getFirst().afterCommit();
            assertEquals(1, calls.get());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void providerFailureIsAuditedInAnIndependentTransaction() {
        AuthMail provider = (purpose, address, token) -> { throw new IllegalStateException(); };
        var transactions = mock(PlatformTransactionManager.class);
        var status = new SimpleTransactionStatus();
        when(transactions.getTransaction(argThat(d ->
                d.getPropagationBehavior() == TransactionDefinition.PROPAGATION_REQUIRES_NEW))).thenReturn(status);
        var audit = mock(AuthSupport.class);
        var user = mock(User.class);
        when(user.getId()).thenReturn(3L);
        TransactionSynchronizationManager.initSynchronization();
        try {
            new MailDelivery(Optional.of(provider), transactions, audit)
                    .send(AuthMail.Purpose.PASSWORD_RESET, user, UUID.randomUUID().toString());
            TransactionSynchronizationManager.getSynchronizations().getFirst().afterCommit();
            verify(audit).audit(null, "PASSWORD_RESET_DELIVERY", 3L, AuditOutcome.FAILURE);
            verify(transactions).commit(status);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
