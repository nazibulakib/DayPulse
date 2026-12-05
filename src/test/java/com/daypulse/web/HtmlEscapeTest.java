package com.daypulse.web;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HtmlEscapeTest {

    @Test
    void escapesDangerousHtmlCharacters() {
        String raw = "<script>alert('xss' & \"1\")</script>";
        String escaped = HtmlEscape.escape(raw);
        assertEquals("&lt;script&gt;alert(&#39;xss&#39; &amp; &quot;1&quot;)&lt;/script&gt;", escaped);
        assertEquals("", HtmlEscape.escape(null));
        assertEquals("", HtmlEscape.escape(""));
    }

    @Test
    void allowsOnlyHttpAndHttpsExternalUrls() {
        assertTrue(HtmlEscape.isAllowedExternalUrl("https://open-meteo.com"));
        assertTrue(HtmlEscape.isAllowedExternalUrl("  HTTP://example.org/test "));

        assertFalse(HtmlEscape.isAllowedExternalUrl("javascript:alert(1)"));
        assertFalse(HtmlEscape.isAllowedExternalUrl("file:///etc/passwd"));
        assertFalse(HtmlEscape.isAllowedExternalUrl("data:text/html,hi"));
        assertFalse(HtmlEscape.isAllowedExternalUrl(null));
        assertFalse(HtmlEscape.isAllowedExternalUrl("   "));
    }
}
