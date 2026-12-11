package com.airlinemanager.player.adapter.in.web;

import com.airlinemanager.player.application.port.in.GetPlayerProfileQuery;
import com.airlinemanager.player.application.port.in.UpdatePlayerProfileCommand;
import com.airlinemanager.player.application.port.in.UpdatePlayerProfileUseCase;
import com.airlinemanager.player.domain.model.AvatarUrl;
import com.airlinemanager.player.domain.model.DisplayName;
import com.airlinemanager.player.domain.model.PlayerId;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The player id comes only from the validated JWT ({@code sub}), never from the path or body:
 * a player can only read and change their own profile.
 */
@RestController
@RequestMapping("/api/players/me")
class PlayerController {

    private final GetPlayerProfileQuery getProfile;
    private final UpdatePlayerProfileUseCase updateProfile;

    PlayerController(GetPlayerProfileQuery getProfile, UpdatePlayerProfileUseCase updateProfile) {
        this.getProfile = getProfile;
        this.updateProfile = updateProfile;
    }

    @GetMapping
    PlayerResponse me(@AuthenticationPrincipal Jwt jwt) {
        return PlayerResponse.from(getProfile.getProfile(PlayerId.of(jwt.getSubject())));
    }

    @PutMapping("/profile")
    PlayerResponse updateProfile(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody UpdateProfileRequest request) {
        UpdatePlayerProfileCommand command = new UpdatePlayerProfileCommand(
                PlayerId.of(jwt.getSubject()),
                new DisplayName(request.displayName()),
                request.avatarUrl() == null ? null : new AvatarUrl(request.avatarUrl()));
        return PlayerResponse.from(updateProfile.updateProfile(command));
    }
}
