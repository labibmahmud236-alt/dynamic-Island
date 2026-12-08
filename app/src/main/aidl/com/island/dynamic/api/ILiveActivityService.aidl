package com.island.dynamic.api;

/**
 * Public AIDL contract allowing external Android apps to post, update, and dismiss
 * custom Live Activities on the Dynamic Island.
 */
interface ILiveActivityService {
    void upsertLiveActivity(
        String id,
        String sourcePackage,
        String title,
        String subtitle,
        float progressFraction,
        String badgeText,
        long accentColorArgb,
        long ttlMillis,
        String pendingActionUri
    );

    void dismissLiveActivity(String id);

    boolean isIslandActive();
}
