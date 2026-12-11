package com.airlinemanager.wallet.adapter.in.web;

import com.airlinemanager.wallet.application.port.in.GetWalletQuery;
import com.airlinemanager.wallet.domain.model.PlayerId;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The player id comes only from the validated JWT ({@code sub}): a player sees only their own wallet. */
@RestController
@RequestMapping("/api/wallets/me")
class WalletController {

    private final GetWalletQuery getWallet;

    WalletController(GetWalletQuery getWallet) {
        this.getWallet = getWallet;
    }

    @GetMapping
    WalletResponse me(@AuthenticationPrincipal Jwt jwt) {
        return WalletResponse.from(getWallet.getWallet(PlayerId.of(jwt.getSubject())));
    }
}
