package com.dh.duckstore.warehouse.api;

import com.dh.duckstore.shared.error.DomainException;
import com.dh.duckstore.shared.error.ErrorCode;
import com.dh.duckstore.warehouse.application.VersionCondition;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Strong ETags carry the duck's version: {@code "7"}. If-Match accepts one ETag or {@code *}.
 * Weak ETags ({@code W/"7"}) never match, because If-Match uses strong comparison (RFC 9110, 13.1.1).
 */
final class ETags {

    private static final Pattern STRONG = Pattern.compile("^\"(\\d{1,18})\"$");
    private static final Pattern WEAK = Pattern.compile("^W/\"\\d{1,18}\"$");

    private ETags() {
    }

    static String of(long version) {
        return "\"" + version + "\"";
    }

    /**
     * @throws DomainException PRECONDITION_REQUIRED when the header is missing,
     *                         INVALID_PRECONDITION when it is not one ETag or "*",
     *                         STALE_VERSION when it is a weak ETag (it can never match)
     */
    static VersionCondition parseIfMatch(String header) {
        if (header == null || header.isBlank()) {
            throw new DomainException(ErrorCode.PRECONDITION_REQUIRED,
                    "Send If-Match with the duck's current ETag, for example If-Match: \"3\"");
        }
        String value = header.trim();
        if (value.equals("*")) {
            return new VersionCondition.Any();
        }
        Matcher strong = STRONG.matcher(value);
        if (strong.matches()) {
            return new VersionCondition.Exactly(Long.parseLong(strong.group(1)));
        }
        if (WEAK.matcher(value).matches()) {
            throw new DomainException(ErrorCode.STALE_VERSION, "A weak ETag never matches If-Match; send the strong ETag");
        }
        throw new DomainException(ErrorCode.INVALID_PRECONDITION,
                "If-Match must be one quoted ETag such as \"3\", or *");
    }
}
