package com.airlinemanager.player.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.player.domain.model.AvatarUrl;
import com.airlinemanager.player.domain.model.DisplayName;
import com.airlinemanager.player.domain.model.PlayerId;
import com.airlinemanager.player.domain.model.Rank;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ValueObjectTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"ab", " pilot", "pilot ", "   "})
    void rejectsInvalidDisplayNames(String value) {
        assertThatThrownBy(() -> new DisplayName(value)).isInstanceOfSatisfying(InvariantViolationException.class,
                e -> assertThat(e.code()).isEqualTo("player.invalid_display_name"));
    }

    @Test
    void displayNameLengthBounds() {
        assertThat(new DisplayName("abc").value()).isEqualTo("abc");
        assertThat(new DisplayName("a".repeat(50)).value()).hasSize(50);
        assertThatThrownBy(() -> new DisplayName("a".repeat(51))).isInstanceOf(InvariantViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "http://cdn.example.com/a.png", "javascript:alert(1)", "https://", "not a url",
            "/relative/a.png"})
    void rejectsNonHttpsAvatarUrls(String value) {
        assertThatThrownBy(() -> new AvatarUrl(value)).isInstanceOfSatisfying(InvariantViolationException.class,
                e -> assertThat(e.code()).isEqualTo("player.invalid_avatar_url"));
    }

    @Test
    void avatarUrlAcceptsHttpsAndLimitsLength() {
        assertThat(new AvatarUrl("https://cdn.example.com/a.png").value()).isEqualTo("https://cdn.example.com/a.png");
        assertThatThrownBy(() -> new AvatarUrl("https://cdn.example.com/" + "a".repeat(500)))
                .isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void rankStartsAtOne() {
        assertThat(Rank.INITIAL.value()).isEqualTo(1);
        assertThatThrownBy(() -> new Rank(0)).isInstanceOfSatisfying(InvariantViolationException.class,
                e -> assertThat(e.code()).isEqualTo("player.invalid_rank"));
    }

    @Test
    void playerIdMustBeAUuid() {
        assertThatThrownBy(() -> PlayerId.of("42")).isInstanceOfSatisfying(InvariantViolationException.class,
                e -> assertThat(e.code()).isEqualTo("player.invalid_player_id"));
    }
}
