package de.wochenplan.imports;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;

import static org.junit.jupiter.api.Assertions.*;

class SecureRecipeFetcherTest {
    @Test
    void onlyHttpAndHttpsOnTheirPublicPortsAreAccepted() {
        assertEquals("https://example.org/recipe", SecureRecipeFetcher.validateUri(
                "https://EXAMPLE.org/recipe#fragment").toString());
        assertEquals("http://example.org/", SecureRecipeFetcher.validateUri("http://example.org").toString());
        assertUrlRejected("file:///etc/passwd");
        assertUrlRejected("https://user:password@example.org/");
        assertUrlRejected("https://example.org:8443/");
        assertUrlRejected("http://example.org:8080/");
        assertUrlRejected("https://example.org/a%2fprivate");
    }

    @Test
    void rejectsNonPublicIpv4Ranges() throws Exception {
        for (String address : new String[]{
                "0.1.2.3", "10.1.2.3", "100.64.0.1", "127.0.0.1", "169.254.1.1",
                "172.16.0.1", "192.168.1.1", "198.18.0.1", "203.0.113.1", "224.0.0.1",
                "240.0.0.1"
        }) {
            assertFalse(SecureRecipeFetcher.isPublicAddress(InetAddress.getByName(address)), address);
        }
        assertTrue(SecureRecipeFetcher.isPublicAddress(InetAddress.getByName("8.8.8.8")));
    }

    @Test
    void permitsOnlyConservativeGlobalIpv6UnicastRanges() throws Exception {
        for (String address : new String[]{
                "::1", "fe80::1", "fc00::1", "2001:db8::1", "2002::1", "ff02::1", "64:ff9b::808:808"
        }) {
            assertFalse(SecureRecipeFetcher.isPublicAddress(InetAddress.getByName(address)), address);
        }
        assertTrue(SecureRecipeFetcher.isPublicAddress(InetAddress.getByName("2606:4700:4700::1111")));
    }

    @Test
    void robotsRulesUseLongestMatchAndAllowWinsTies() {
        SecureRecipeFetcher.RobotsPolicy policy = SecureRecipeFetcher.RobotsPolicy.parse("""
                User-agent: WochenplanRecipeImporter
                Disallow: /recipe
                Allow: /recipe/public$
                Disallow: /private*
                User-agent: *
                Disallow: /
                """);

        assertTrue(policy.allows("/recipe/public"));
        assertFalse(policy.allows("/recipe/private"));
        // The specific product-token group takes precedence over the wildcard group.
        assertTrue(policy.allows("/anything"));
    }

    @Test
    void robotPolicyDefaultsToFailingClosedOnlyWhenValidDisallowMatches() {
        SecureRecipeFetcher.RobotsPolicy policy = SecureRecipeFetcher.RobotsPolicy.parse(
                "User-agent: *\nDisallow: /blocked\n");
        assertFalse(policy.allows("/blocked/page"));
        assertTrue(policy.allows("/public"));
    }

    @Test
    void robotsRulesNormalizeEncodedUnreservedPathCharacters() {
        SecureRecipeFetcher.RobotsPolicy policy = SecureRecipeFetcher.RobotsPolicy.parse(
                "User-agent: *\nDisallow: /private\n");
        assertFalse(policy.allows("/%70rivate/recipe"));
    }

    @Test
    void sitemapMetadataDoesNotInvalidateRobotsRules() {
        SecureRecipeFetcher.RobotsPolicy policy = SecureRecipeFetcher.RobotsPolicy.parse("""
                User-agent: *
                Disallow: /wp-admin/
                Allow: /wp-admin/admin-ajax.php

                Sitemap: https://example.org/sitemap.xml
                """);
        assertTrue(policy.allows("/kaspressknoedel/"));
        assertFalse(policy.allows("/wp-admin/settings"));
    }

    @Test
    void malformedRobotsFileIsNotTreatedAsPermission() {
        ImportException failure = assertThrows(ImportException.class,
                () -> SecureRecipeFetcher.RobotsPolicy.parse("not a robots directive"));
        assertEquals("ROBOTS", failure.code());
    }

    private void assertUrlRejected(String value) {
        ImportException failure = assertThrows(ImportException.class,
                () -> SecureRecipeFetcher.validateUri(value));
        assertEquals("URL", failure.code());
    }
}
