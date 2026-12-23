package com.bookedmr.backend.auth.service;

import java.util.Optional;

import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.bookedmr.backend.audit.enums.AuditOutcome;
import com.bookedmr.backend.user.entity.User;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class MailDelivery {
    private final Optional<AuthMail> provider;
    private final PlatformTransactionManager transactions;
    private final AuthSupport auth;

    void requireConfigured() {
        if (provider.isEmpty()) throw new AuthFailure(AuthFailure.Code.UNAVAILABLE);
    }

    void send(AuthMail.Purpose purpose, User user, String token) {
        AuthMail mail = provider.orElseThrow();
        String address = user.getEmail();
        Long id = user.getId();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    mail.deliver(purpose, address, token);
                } catch (RuntimeException failure) {
                    // Provider exceptions can contain secrets. Never propagate them to logs or clients.
                    var audit = new TransactionTemplate(transactions);
                    audit.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                    audit.executeWithoutResult(status ->
                            auth.audit(null, purpose.name() + "_DELIVERY", id, AuditOutcome.FAILURE));
                }
            }
        });
    }
}
