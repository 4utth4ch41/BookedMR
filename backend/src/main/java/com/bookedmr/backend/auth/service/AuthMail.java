package com.bookedmr.backend.auth.service;

// Implementations must keep tokens out of logs, exception messages and persistent storage.
public interface AuthMail {
    enum Purpose { ACTIVATION, PASSWORD_RESET }

    void deliver(Purpose purpose, String email, String token);
}
