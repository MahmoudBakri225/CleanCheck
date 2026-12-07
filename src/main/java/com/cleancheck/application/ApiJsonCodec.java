package com.cleancheck.application;

import com.cleancheck.report.JsonReportExporter;

/** Minimal zero-dependency JSON field extractors and string escaper for HTTP API handlers. */
final class ApiJsonCodec {

    private ApiJsonCodec() {
    }

    static String quote(String s) {
        return JsonReportExporter.quote(s);
    }

    /** Extracts a single JSON string property value while ignoring text inside other JSON strings. */
    static String jsonStringField(String json, String field) {
        String found = null;
        int i = 0;
        while (i < json.length()) {
            if (json.charAt(i) != '"') {
                i++;
                continue;
            }
            int keyEnd = findClosingQuote(json, i + 1);
            if (keyEnd < 0) {
                return null;
            }
            int valStart = skipColonAndSpace(json, keyEnd + 1);
            if (valStart < 0 || !field.equals(json.substring(i + 1, keyEnd))) {
                i = keyEnd + 1;
                continue;
            }
            if (valStart >= json.length() || json.charAt(valStart) != '"') {
                return null;
            }
            int valEnd = findClosingQuote(json, valStart + 1);
            if (valEnd < 0 || found != null) {
                return null;
            }
            found = decodeJsonString(json.substring(valStart + 1, valEnd));
            if (found == null) {
                return null;
            }
            i = valEnd + 1;
        }
        return found;
    }

    /** Extracts a single non-negative integer property value while ignoring text inside other JSON strings. */
    static String jsonPositiveIntField(String json, String fieldName) {
        String found = null;
        int i = 0;
        while (i < json.length()) {
            if (json.charAt(i) != '"') {
                i++;
                continue;
            }
            int keyEnd = findClosingQuote(json, i + 1);
            if (keyEnd < 0) {
                return null;
            }
            int valStart = skipColonAndSpace(json, keyEnd + 1);
            if (valStart < 0 || !fieldName.equals(json.substring(i + 1, keyEnd))) {
                i = keyEnd + 1;
                continue;
            }
            int valEnd = scanDigitsEnd(json, valStart);
            if (valEnd == valStart || found != null) {
                return null;
            }
            found = json.substring(valStart, valEnd);
            i = valEnd;
        }
        return found;
    }

    private static int scanDigitsEnd(String json, int start) {
        int i = start;
        while (i < json.length() && Character.isDigit(json.charAt(i))) {
            i++;
        }
        return i;
    }

    private static int findClosingQuote(String json, int start) {
        int i = start;
        while (i < json.length()) {
            char c = json.charAt(i);
            if (c == '\\') {
                i += 2;
                continue;
            }
            if (c == '"') {
                return i;
            }
            i++;
        }
        return -1;
    }

    private static int skipColonAndSpace(String json, int index) {
        int i = skipSpace(json, index);
        if (i >= json.length() || json.charAt(i) != ':') {
            return -1;
        }
        return skipSpace(json, i + 1);
    }

    private static int skipSpace(String json, int index) {
        int i = index;
        while (i < json.length() && Character.isWhitespace(json.charAt(i))) {
            i++;
        }
        return i;
    }

    private static String decodeJsonString(String raw) {
        StringBuilder decoded = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c != '\\') {
                decoded.append(c);
                continue;
            }
            if (++i >= raw.length()) {
                return null;
            }
            if (raw.charAt(i) == 'u') {
                Character hex = decodeUnicodeEscape(raw, i + 1);
                if (hex == null) {
                    return null;
                }
                decoded.append(hex.charValue());
                i += 4;
                continue;
            }
            Character simple = decodeSimpleEscape(raw.charAt(i));
            if (simple == null) {
                return null;
            }
            decoded.append(simple.charValue());
        }
        return decoded.toString();
    }

    private static Character decodeUnicodeEscape(String raw, int hexStart) {
        final int hexLength = 4;
        if (hexStart + hexLength > raw.length()) {
            return null;
        }
        try {
            return (char) Integer.parseInt(raw.substring(hexStart, hexStart + hexLength), 16);
        } catch (NumberFormatException malformed) {
            return null;
        }
    }

    private static Character decodeSimpleEscape(char escaped) {
        return switch (escaped) {
            case '\\', '"', '/' -> escaped;
            case 'b' -> '\b';
            case 'f' -> '\f';
            case 'n' -> '\n';
            case 'r' -> '\r';
            case 't' -> '\t';
            default -> null;
        };
    }
}
