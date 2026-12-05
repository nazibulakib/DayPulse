package com.daypulse.web;

import java.util.Locale;

/**
 * Utility for strict HTML escaping and safe external URL validation.
 * Used before inserting any text into WebView HTML templates.
 */
public final class HtmlEscape {

    private HtmlEscape() {
    }

    /**
     * Escapes special HTML characters so untrusted text cannot inject markup or scripts.
     *
     * @param input raw text (may be {@code null})
     * @return HTML-escaped string, or empty string if {@code input} is {@code null}
     */
    public static String escape(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(input.length() + 16);
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#39;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    /**
     * Checks whether a URL is a safe external web link ({@code http} or {@code https}).
     * Rejects {@code javascript:}, {@code file:}, {@code data:}, and malformed schemes.
     *
     * @param url candidate URL string
     * @return {@code true} when the URL uses http or https
     */
    public static boolean isAllowedExternalUrl(String url) {
        if (url == null) {
            return false;
        }
        String trimmed = url.trim().toLowerCase(Locale.ROOT);
        return trimmed.startsWith("https://") || trimmed.startsWith("http://");
    }
}
