package com.airlinemanager.wallet.domain.cashflow;

import com.airlinemanager.domaincore.InvariantViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HistoryCursorTest {

    static final UUID ID = UUID.fromString("01a26388-4576-79b3-8de1-ae34a18ef963");

    static String b64(String raw) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void roundTripsWithPostgresMicroseconds() {
        HistoryCursor cursor = new HistoryCursor(Instant.parse("2026-12-13T08:15:30.123456Z"), ID);

        String encoded = cursor.encode();

        assertThat(encoded).matches("[A-Za-z0-9_-]+");
        assertThat(HistoryCursor.decode(encoded)).isEqualTo(cursor);
    }

    @Test
    void roundTripsWholeSecondsAndNanoseconds() {
        for (String t : new String[] {"2026-12-13T08:15:30Z", "2026-12-13T08:15:30.000000001Z", "1970-01-01T00:00:00Z"}) {
            HistoryCursor cursor = new HistoryCursor(Instant.parse(t), ID);
            assertThat(HistoryCursor.decode(cursor.encode())).isEqualTo(cursor);
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "not base64 !", "%%%", "abc"})
    void garbageIsInvalidCursor(String encoded) {
        assertInvalid(encoded);
    }

    @Test
    void wellFormedBase64ThatIsNotACursorIsInvalid() {
        assertInvalid(b64("2026-12-13T08:15:30Z"));                       // no separator
        assertInvalid(b64("2026-12-13T08:15:30Z~" + ID + "~x"));           // two separators
        assertInvalid(b64("~" + ID));                                      // no time
        assertInvalid(b64("yesterday~" + ID));                             // not an instant
        assertInvalid(b64("2026-12-13T08:15:30Z~not-a-uuid"));            // not a uuid
        assertInvalid(b64("2026-12-13T08:15:30Z~1-1-1-1-1"));             // lenient uuid form
        assertInvalid(b64("2026-12-13T08:15:30Z~" + ID.toString().toUpperCase()));
    }

    @Test
    void anOverlongCursorIsRejectedBeforeDecoding() {
        assertInvalid("A".repeat(HistoryCursor.MAX_ENCODED_LENGTH + 1));
    }

    private static void assertInvalid(String encoded) {
        assertThatThrownBy(() -> HistoryCursor.decode(encoded))
                .isInstanceOf(InvariantViolationException.class)
                .extracting(e -> ((InvariantViolationException) e).code())
                .isEqualTo("wallet.invalid_cursor");
    }
}
