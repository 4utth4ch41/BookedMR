package com.bookedmr.backend.auth.bootstrap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class EmailPolicyTests {
    @Test
    void namesUseUnicodeCodePoints() {
        String name = "🌙".repeat(100);
        assertEquals(name, PrepareSeed.name(" " + name + " "));
        assertThrows(IllegalArgumentException.class, () -> PrepareSeed.name(name + "x"));
        assertThrows(IllegalArgumentException.class, () -> PrepareSeed.name("  "));
        assertThrows(IllegalArgumentException.class, () -> PrepareSeed.name(null));
    }

    @Test
    void invalidDomainConfigurationStopsBeforePrompting() {
        for (String config : new String[]{null, "", " ", "example.org,", "*.example.org", "a..b", "-a.org"}) {
            assertThrows(IllegalArgumentException.class, () -> new EmailPolicy(config));
        }
    }

    @Test
    void emailRequiresAnExactConfiguredDomainAndValidSyntax() {
        var policy = new EmailPolicy("Example.Org, example.net");
        assertEquals("a@example.org", policy.validate(" A@EXAMPLE.ORG "));
        assertEquals("a@example.net", policy.validate("a@example.net"));
        for (String invalid : new String[]{null, "", "bad", "a@sub.example.org", "a@badexample.org",
                "a@other.org", "a b@example.org", "a..b@example.org", "a@@example.org"}) {
            assertThrows(IllegalArgumentException.class, () -> policy.validate(invalid));
        }
    }

    @Test
    void emailLengthBoundary() {
        String domain = ("a".repeat(62) + ".").repeat(3) + "org";
        var policy = new EmailPolicy(domain);
        String email = "x".repeat(61) + "@" + domain;
        assertEquals(254, email.length());
        assertEquals(email, policy.validate(email));
        assertThrows(IllegalArgumentException.class, () -> policy.validate("x" + email));
    }
}
