package com.airlinemanager.player.application.port.in;

public interface UpdatePlayerProfileUseCase {

    /** @throws com.airlinemanager.player.domain.exception.PlayerNotFoundException */
    PlayerProfile updateProfile(UpdatePlayerProfileCommand command);
}
