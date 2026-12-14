package com.airlinemanager.staff.application.port.in;

/** Keeps the jobs of the player's assets from network and fleet events (round 10 brief, A). */
public interface RecordAssetUseCase {

    enum Outcome {
        /** The jobs changed. */
        APPLIED,
        /** The asset was already known (a repeat, or a late open after its removal). */
        ALREADY_KNOWN,
        /** A removal of an asset never seen: a tombstone is stored so a late open is ignored. */
        TOMBSTONED,
        DUPLICATE_EVENT
    }

    Outcome assetOpened(AssetFact fact);

    Outcome assetRemoved(AssetFact fact);
}
