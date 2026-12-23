package com.bookedmr.backend.auth.bootstrap;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import jakarta.validation.Validation;
import jakarta.validation.constraints.Email;

public final class EmailPolicy {
    private static final String LABEL = "[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?";
    private static final Pattern DOMAIN = Pattern.compile(LABEL + "(?:\\." + LABEL + ")*");
    private final Set<String> domains = new HashSet<>();

    public EmailPolicy(String configured) {
        if (configured == null) {
            throw new IllegalArgumentException();
        }
        for (String item : configured.split(",", -1)) {
            String domain = item.strip().toLowerCase(Locale.ROOT);
            if (domain.length() > 253 || !DOMAIN.matcher(domain).matches()) {
                throw new IllegalArgumentException();
            }
            domains.add(domain);
        }
    }

    private record Address(@Email String value) {}

    public String validate(String input) {
        if (input == null) {
            throw new IllegalArgumentException();
        }
        String email = input.strip().toLowerCase(Locale.ROOT);
        int at = email.lastIndexOf('@');
        if (at < 1 || email.codePointCount(0, email.length()) > 254 || !domains.contains(email.substring(at + 1))) {
            throw new IllegalArgumentException();
        }
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            if (!factory.getValidator().validate(new Address(email)).isEmpty()) {
                throw new IllegalArgumentException();
            }
        }
        return email;
    }
}
